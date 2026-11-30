package co.gymplatform.notifications.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.TestcontainersConfiguration;
import co.gymplatform.notifications.domain.NotificationCategory;

/** Borrado de avisos antiguos (Tarea 10.8). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class NotificationRetentionTests {

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private Notifier notifier;

	@Autowired
	private NotificationRetentionService retentionService;

	@Autowired
	private EntityManager entityManager;

	private UUID ana;

	@BeforeEach
	void setUp() {
		ana = jdbc.queryForObject("""
				INSERT INTO users (email, password_hash, status, email_verified_at)
				VALUES ('ana@ejemplo.com', 'hash-ficticio', 'ACTIVE', now()) RETURNING id""", UUID.class);
	}

	/** Aviso de membresia (con correo pendiente) creado hace {@code age}. */
	private UUID noticeAged(String title, Duration age) {
		notifier.notify(Notice.of(ana, NotificationCategory.MEMBERSHIP, "TEST", title, "Cuerpo", null));
		UUID id = jdbc.queryForObject("SELECT id FROM notifications WHERE user_id = ? AND title = ?", UUID.class, ana,
				title);
		jdbc.update("UPDATE notifications SET created_at = ? WHERE id = ?", Timestamp.from(Instant.now().minus(age)),
				id);
		return id;
	}

	private int count(String table) {
		return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
	}

	@Test
	void seBorranSoloLosAvisosMasAntiguosQueElTiempoDeConservacion() {
		noticeAged("Viejo", Duration.ofDays(91));
		UUID reciente = noticeAged("Reciente", Duration.ofDays(89));
		assertThat(count("notification_deliveries")).isEqualTo(2);

		assertThat(retentionService.purge()).isEqualTo(1);

		assertThat(jdbc.queryForList("SELECT id FROM notifications WHERE user_id = ?", UUID.class, ana))
				.containsExactly(reciente);
		// Su correo pendiente se borro con el aviso.
		assertThat(count("notification_deliveries")).isEqualTo(1);
		assertThat(retentionService.purge()).isZero();
	}

	@Test
	void elTiempoDeConservacionLoDefineElGimnasio() {
		entityManager.flush();
		entityManager.clear();
		jdbc.update("""
				INSERT INTO gym_settings (id, name, notification_retention_days) VALUES (1, 'Gimnasio Avisos', 30)
				ON CONFLICT (id) DO UPDATE SET notification_retention_days = 30""");
		noticeAged("De hace 45 dias", Duration.ofDays(45));
		noticeAged("De hace 10 dias", Duration.ofDays(10));

		assertThat(retentionService.purge()).isEqualTo(1);
		assertThat(jdbc.queryForList("SELECT title FROM notifications WHERE user_id = ?", String.class, ana))
				.containsExactly("De hace 10 dias");
	}

}
