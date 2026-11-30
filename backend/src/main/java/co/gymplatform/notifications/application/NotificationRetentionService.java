package co.gymplatform.notifications.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import co.gymplatform.gymmanagement.application.GymSettingsQueryService;

/**
 * Borra los avisos mas antiguos que el tiempo de conservacion del gimnasio
 * (90 dias por defecto; Diseno 09, seccion 7). Sus entregas por correo se
 * borran en cascada. Es minimizacion de datos: no se guarda lo que ya no sirve.
 *
 * Borra por lotes, cada uno en su propia transaccion corta, para no
 * bloquear la tabla si hay muchos avisos.
 */
@Service
public class NotificationRetentionService {

	static final int BATCH_SIZE = 5000;

	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final GymSettingsQueryService gymSettings;
	private final Clock clock;

	public NotificationRetentionService(JdbcTemplate jdbc, PlatformTransactionManager transactionManager,
			GymSettingsQueryService gymSettings, Clock clock) {
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactionManager);
		this.gymSettings = gymSettings;
		this.clock = clock;
	}

	/** @return cuantos avisos se borraron. */
	public int purge() {
		return purge(clock.instant());
	}

	public int purge(Instant now) {
		int days = gymSettings.rules().notificationRetentionDays();
		Timestamp cutoff = Timestamp.from(now.minus(Duration.ofDays(days)));
		int total = 0;
		while (true) {
			Integer deleted = transaction.execute(status -> jdbc.update("""
					DELETE FROM notifications
					WHERE id IN (SELECT id FROM notifications WHERE created_at < ? ORDER BY created_at LIMIT ?)""",
					cutoff, BATCH_SIZE));
			int count = deleted == null ? 0 : deleted;
			total += count;
			if (count < BATCH_SIZE) {
				return total;
			}
		}
	}

}
