package co.gymplatform.notifications.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.notifications.domain.NotificationCategory;

/**
 * Envia los correos pendientes de la bandeja de salida (Diseno 09, seccion 5).
 *
 * 1. Aparta un lote de entregas vencidas en una transaccion corta
 *    (FOR UPDATE SKIP LOCKED): suma el intento y corre su hora LEASE minutos.
 *    Si el servidor se apaga a mitad de envio, la entrega vuelve a estar
 *    disponible al terminar ese plazo; otra instancia nunca toma la misma.
 * 2. Envia cada correo FUERA de la transaccion: un servidor de correo lento
 *    no mantiene bloqueada la base de datos.
 * 3. Guarda el resultado: enviado, reintento con espera creciente, fallido
 *    tras MAX_ATTEMPTS intentos, u omitido si la cuenta ya no puede recibir
 *    correos o la persona los apago.
 *
 * Garantia "al menos una vez": en el caso raro de que el correo salga y el
 * servidor se caiga antes de guardar el resultado, se puede repetir.
 */
@Service
public class EmailDeliveryService {

	/** Esperas antes de cada reintento: 1, 5, 15, 60 y 240 minutos. */
	static final List<Duration> BACKOFF = List.of(Duration.ofMinutes(1), Duration.ofMinutes(5),
			Duration.ofMinutes(15), Duration.ofMinutes(60), Duration.ofMinutes(240));

	/** El primer intento mas un reintento por cada espera. */
	static final int MAX_ATTEMPTS = BACKOFF.size() + 1;

	static final Duration LEASE = Duration.ofMinutes(10);

	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final EmailSender emailSender;
	private final GymSettingsQueryService gymSettings;
	private final Clock clock;
	private final int batchSize;

	public EmailDeliveryService(JdbcTemplate jdbc, PlatformTransactionManager transactionManager,
			EmailSender emailSender,
			GymSettingsQueryService gymSettings, Clock clock,
			@Value("${gym.notifications.delivery-batch-size:50}") int batchSize) {
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactionManager);
		this.emailSender = emailSender;
		this.gymSettings = gymSettings;
		this.clock = clock;
		this.batchSize = batchSize;
	}

	/** Procesa un lote de correos vencidos. */
	public DeliveryRun sendDue() {
		List<Claimed> claimed = transaction.execute(status -> claim());
		if (claimed == null || claimed.isEmpty()) {
			return new DeliveryRun(0, 0, 0, 0);
		}
		String gymName = gymSettings.gymName();
		int sent = 0;
		int retried = 0;
		int failed = 0;
		int skipped = 0;
		for (Claimed delivery : claimed) {
			switch (deliver(delivery, gymName)) {
				case SENT -> sent++;
				case RETRY -> retried++;
				case FAILED -> failed++;
				case SKIPPED -> skipped++;
			}
		}
		return new DeliveryRun(sent, retried, failed, skipped);
	}

	private List<Claimed> claim() {
		Instant now = clock.instant();
		return jdbc.query("""
				WITH due AS (
				    SELECT id FROM notification_deliveries
				    WHERE status = 'PENDING' AND channel = 'EMAIL' AND next_attempt_at <= ?
				    ORDER BY next_attempt_at, id
				    LIMIT ?
				    FOR UPDATE SKIP LOCKED)
				UPDATE notification_deliveries d
				SET attempts = d.attempts + 1, next_attempt_at = ?, updated_at = ?
				FROM due, notifications n, users u
				WHERE d.id = due.id AND n.id = d.notification_id AND u.id = n.user_id
				RETURNING d.id, d.attempts, n.category, n.title, n.body, u.email,
				          (u.status = 'ACTIVE' AND u.email_verified_at IS NOT NULL) AS eligible,
				          (SELECT p.email_enabled FROM notification_preferences p
				           WHERE p.user_id = n.user_id AND p.category = n.category) AS email_enabled""",
				(rs, row) -> {
					NotificationCategory category = NotificationCategory.valueOf(rs.getString("category"));
					Boolean choice = rs.getObject("email_enabled", Boolean.class);
					return new Claimed(rs.getObject("id", UUID.class), rs.getInt("attempts"), category,
							rs.getString("title"), rs.getString("body"), rs.getString("email"),
							rs.getBoolean("eligible"), choice == null ? category.emailByDefault() : choice);
				}, Timestamp.from(now), batchSize, Timestamp.from(now.plus(LEASE)), Timestamp.from(now));
	}

	private Outcome deliver(Claimed delivery, String gymName) {
		if (!delivery.eligible()) {
			return finish(delivery.id(), "SKIPPED", "ACCOUNT_NOT_ELIGIBLE");
		}
		if (!delivery.emailEnabled()) {
			return finish(delivery.id(), "SKIPPED", "EMAIL_DISABLED");
		}
		try {
			emailSender.send(new EmailMessage(delivery.email(), delivery.title(), body(delivery, gymName)));
		}
		catch (RuntimeException ex) {
			// Solo el tipo de error: el mensaje podria incluir la direccion de correo.
			String error = ex.getClass().getSimpleName();
			if (delivery.attempts() >= MAX_ATTEMPTS) {
				return finish(delivery.id(), "FAILED", error);
			}
			Instant next = clock.instant().plus(BACKOFF.get(delivery.attempts() - 1));
			jdbc.update("""
					UPDATE notification_deliveries SET next_attempt_at = ?, last_error = ?, updated_at = ?
					WHERE id = ? AND status = 'PENDING'""", Timestamp.from(next), truncate(error),
					Timestamp.from(clock.instant()), delivery.id());
			return Outcome.RETRY;
		}
		Timestamp now = Timestamp.from(clock.instant());
		jdbc.update("""
				UPDATE notification_deliveries
				SET status = 'SENT', sent_at = ?, next_attempt_at = NULL, last_error = NULL, updated_at = ?
				WHERE id = ? AND status = 'PENDING'""", now, now, delivery.id());
		return Outcome.SENT;
	}

	private Outcome finish(UUID deliveryId, String status, String error) {
		jdbc.update("""
				UPDATE notification_deliveries SET status = ?, next_attempt_at = NULL, last_error = ?, updated_at = ?
				WHERE id = ? AND status = 'PENDING'""", status, truncate(error), Timestamp.from(clock.instant()),
				deliveryId);
		return "FAILED".equals(status) ? Outcome.FAILED : Outcome.SKIPPED;
	}

	/** Texto plano. Sin datos privados: el aviso ya se escribio sin ellos. */
	static String body(Claimed delivery, String gymName) {
		return """
				Hola,

				%s

				%s

				---
				Recibes este correo porque tienes activados los avisos de %s por correo.
				Puedes desactivarlos en la app, en la sección de notificaciones.
				""".formatted(delivery.body(), gymName, delivery.category().label());
	}

	private static String truncate(String error) {
		return error.length() <= 100 ? error : error.substring(0, 100);
	}

	private enum Outcome {
		SENT, RETRY, FAILED, SKIPPED
	}

	record Claimed(UUID id, int attempts, NotificationCategory category, String title, String body, String email,
			boolean eligible, boolean emailEnabled) {

		/** No se imprime el correo de la persona en los registros. */
		@Override
		public String toString() {
			return "Claimed[id=" + id + ", attempts=" + attempts + "]";
		}

	}

	public record DeliveryRun(int sent, int retried, int failed, int skipped) {

		public int total() {
			return sent + retried + failed + skipped;
		}

	}

}
