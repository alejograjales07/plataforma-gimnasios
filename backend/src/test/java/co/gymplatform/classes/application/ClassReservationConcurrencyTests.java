package co.gymplatform.classes.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import co.gymplatform.TestcontainersConfiguration;
import co.gymplatform.shared.error.ApiException;

/**
 * Reservas que llegan EXACTAMENTE al mismo tiempo. Sin la instruccion
 * atomica, ambas verian "queda 1 cupo" y la clase quedaria sobrevendida.
 *
 * Sin @Transactional: cada hilo necesita su propia transaccion confirmada.
 * Por eso la prueba limpia sus datos al terminar.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class ClassReservationConcurrencyTests {

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Bogota"));

	@Autowired
	private ClassReservationService reservationService;

	@Autowired
	private JdbcTemplate jdbc;

	private UUID sede;
	private UUID plan;
	private UUID tipo;
	private UUID horario;
	private UUID admin;

	@BeforeEach
	void datos() {
		sede = jdbc.queryForObject(
				"INSERT INTO branches (name, slug) VALUES ('Sede Concurrencia Clases', 'concurrencia-clases') RETURNING id",
				UUID.class);
		plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('CONCURRENCIA_CLASES', 'Concurrencia', 'TIME_BASED', 'MONTHS', 1, 'ALL_BRANCHES', 1) RETURNING id""",
				UUID.class);
		admin = user("concurrencia.admin@ejemplo.com");
		tipo = jdbc.queryForObject("INSERT INTO class_types (name) VALUES ('Concurrencia Clases') RETURNING id",
				UUID.class);
		horario = jdbc.queryForObject("""
				INSERT INTO class_schedules (class_type_id, branch_id, day_of_week, start_time, duration_minutes,
				                             capacity, valid_from, created_by)
				VALUES (?, ?, 1, '19:00', 60, 1, ?, ?) RETURNING id""", UUID.class, tipo, sede, TODAY, admin);
	}

	@AfterEach
	void limpiar() {
		jdbc.update("DELETE FROM class_reservations WHERE session_id IN (SELECT id FROM class_sessions WHERE schedule_id = ?)",
				horario);
		jdbc.update("DELETE FROM class_sessions WHERE schedule_id = ?", horario);
		jdbc.update("DELETE FROM class_schedules WHERE id = ?", horario);
		jdbc.update("DELETE FROM class_types WHERE id = ?", tipo);
		jdbc.update("DELETE FROM memberships WHERE plan_id = ?", plan);
		jdbc.update("DELETE FROM membership_plans WHERE id = ?", plan);
		jdbc.update("DELETE FROM member_verifications WHERE review_branch_id = ?", sede);
		// Avisos y preferencias de estas personas (sus entregas se borran en cascada).
		jdbc.update("""
				DELETE FROM notifications WHERE user_id IN
				    (SELECT id FROM users WHERE email LIKE 'concurrencia.%@ejemplo.com')""");
		jdbc.update("""
				DELETE FROM notification_preferences WHERE user_id IN
				    (SELECT id FROM users WHERE email LIKE 'concurrencia.%@ejemplo.com')""");
		jdbc.update("DELETE FROM users WHERE email LIKE 'concurrencia.%@ejemplo.com'");
		jdbc.update("DELETE FROM branches WHERE id = ?", sede);
	}

	@Test
	void dosPersonasPorElUltimoCupoSoloUnaLoObtiene() throws Exception {
		UUID sesion = session(1);
		UUID ana = member("concurrencia.ana@ejemplo.com");
		UUID beto = member("concurrencia.beto@ejemplo.com");

		List<String> resultados = race(() -> attempt(ana, sesion), () -> attempt(beto, sesion));

		assertThat(resultados).containsExactlyInAnyOrder("OK", "SESSION_FULL");
		assertThat(jdbc.queryForObject("SELECT reserved_count FROM class_sessions WHERE id = ?", Integer.class, sesion))
				.isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM class_reservations WHERE session_id = ?", Integer.class,
				sesion)).isEqualTo(1);
	}

	@Test
	void unDobleClicSoloCreaUnaReserva() throws Exception {
		UUID sesion = session(10);
		UUID ana = member("concurrencia.ana@ejemplo.com");

		List<String> resultados = race(() -> attempt(ana, sesion), () -> attempt(ana, sesion));

		assertThat(resultados).containsExactlyInAnyOrder("OK", "ALREADY_BOOKED");
		assertThat(jdbc.queryForObject("SELECT reserved_count FROM class_sessions WHERE id = ?", Integer.class, sesion))
				.isEqualTo(1);
	}

	// ---------------------------------------------------------------- ayudas

	private List<String> race(Callable<String> a, Callable<String> b) throws Exception {
		CyclicBarrier salida = new CyclicBarrier(2);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			var fa = pool.submit(() -> {
				salida.await(10, TimeUnit.SECONDS);
				return a.call();
			});
			var fb = pool.submit(() -> {
				salida.await(10, TimeUnit.SECONDS);
				return b.call();
			});
			return List.of(fa.get(30, TimeUnit.SECONDS), fb.get(30, TimeUnit.SECONDS));
		}
		finally {
			pool.shutdownNow();
		}
	}

	/** "OK" si reservo; si no, el codigo del error. */
	private String attempt(UUID userId, UUID sessionId) {
		try {
			reservationService.reserve(userId, sessionId);
			return "OK";
		}
		catch (ApiException ex) {
			return ex.getCode();
		}
	}

	private UUID session(int cupos) {
		Instant startsAt = Instant.now().plus(Duration.ofDays(1));
		return jdbc.queryForObject("""
				INSERT INTO class_sessions (schedule_id, class_type_id, branch_id, starts_at, ends_at, capacity)
				VALUES (?, ?, ?, ?, ?, ?) RETURNING id""", UUID.class, horario, tipo, sede, Timestamp.from(startsAt),
				Timestamp.from(startsAt.plus(Duration.ofHours(1))), cupos);
	}

	private UUID user(String email) {
		return jdbc.queryForObject(
				"INSERT INTO users (email, password_hash, status) VALUES (?, 'hash-ficticio', 'ACTIVE') RETURNING id",
				UUID.class, email);
	}

	private UUID member(String email) {
		UUID id = user(email);
		jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", id, admin, sede);
		jdbc.update("""
				INSERT INTO memberships (user_id, plan_id, sold_at_branch_id, plan_name_snapshot, price_cop_snapshot,
				                         plan_snapshot, start_date, end_date, origin, registered_by)
				VALUES (?, ?, ?, 'Concurrencia', 1, '{"branchAccess": "ALL_BRANCHES", "includesGroupClasses": true}'::jsonb,
				        ?, ?, 'RECEPTION', ?)""", id, plan, sede, TODAY, TODAY.plusDays(29), admin);
		return id;
	}

}
