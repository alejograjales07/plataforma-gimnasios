package co.gymplatform.notifications.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

/**
 * Punto de entrada de los demas modulos para avisar a una persona
 * (Diseno 09, seccion 5).
 *
 * Se ejecuta DENTRO de la transaccion de quien avisa (MANDATORY): si la
 * venta, la reserva o la cancelacion falla y se deshace, el aviso tambien.
 * Guarda el aviso en la bandeja y, si la persona tiene el correo encendido
 * para ese grupo, deja una entrega pendiente que envia otra tarea.
 *
 * Usa "ON CONFLICT DO NOTHING" para la clave unica: un duplicado no aborta
 * la transaccion de PostgreSQL, simplemente no crea nada.
 */
@Service
public class Notifier {

	private final JdbcTemplate jdbc;
	private final JsonMapper jsonMapper;
	private final Clock clock;

	public Notifier(JdbcTemplate jdbc, JsonMapper jsonMapper, Clock clock) {
		this.jdbc = jdbc;
		this.jsonMapper = jsonMapper;
		this.clock = clock;
	}

	/** @return true si se creo el aviso; false si ya existia uno con la misma clave. */
	@Transactional(propagation = Propagation.MANDATORY)
	public boolean notify(Notice notice) {
		Timestamp now = Timestamp.from(clock.instant());
		List<UUID> created = jdbc.query("""
				INSERT INTO notifications (user_id, category, type, title, body, data, dedup_key, created_at)
				VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb), ?, ?)
				ON CONFLICT (dedup_key) DO NOTHING
				RETURNING id""", (rs, row) -> rs.getObject(1, UUID.class), notice.userId(),
				notice.category().name(), notice.type(), notice.title(), notice.body(),
				jsonMapper.writeValueAsString(notice.data()), notice.dedupKey(), now);
		if (created.isEmpty()) {
			return false;
		}
		jdbc.update("""
				INSERT INTO notification_deliveries (notification_id, channel, next_attempt_at, created_at, updated_at)
				SELECT ?, 'EMAIL', ?, ?, ?
				WHERE COALESCE((SELECT p.email_enabled FROM notification_preferences p
				                WHERE p.user_id = ? AND p.category = ?), ?)""", created.get(0), now, now, now,
				notice.userId(), notice.category().name(), notice.category().emailByDefault());
		return true;
	}

}
