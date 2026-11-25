package co.gymplatform.classes.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import co.gymplatform.TestcontainersConfiguration;
import co.gymplatform.shared.error.ApiException;

/**
 * Dos miembros piden la MISMA franja al mismo tiempo: solo uno la obtiene.
 * Sin @Transactional (cada hilo confirma su propia transaccion); limpia al terminar.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class PersonalBookingConcurrencyTests {

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Bogota"));

	@Autowired
	private PersonalBookingService bookingService;

	@Autowired
	private JdbcTemplate jdbc;

	private UUID sede;
	private UUID plan;

	@AfterEach
	void limpiar() {
		jdbc.update("DELETE FROM personal_bookings WHERE slot_id IN (SELECT id FROM instructor_slots WHERE branch_id = ?)",
				sede);
		jdbc.update("DELETE FROM instructor_slots WHERE branch_id = ?", sede);
		jdbc.update("DELETE FROM user_roles WHERE branch_id = ?", sede);
		jdbc.update("DELETE FROM instructor_authorizations WHERE branch_id = ?", sede);
		jdbc.update("""
				DELETE FROM instructor_profiles WHERE user_id IN
				    (SELECT id FROM users WHERE email LIKE 'concurrencia.pers.%@ejemplo.com')""");
		jdbc.update("DELETE FROM memberships WHERE plan_id = ?", plan);
		jdbc.update("DELETE FROM membership_plans WHERE id = ?", plan);
		jdbc.update("DELETE FROM member_verifications WHERE review_branch_id = ?", sede);
		// Avisos y preferencias de estas personas (sus entregas se borran en cascada).
		jdbc.update("""
				DELETE FROM notifications WHERE user_id IN
				    (SELECT id FROM users WHERE email LIKE 'concurrencia.pers.%@ejemplo.com')""");
		jdbc.update("""
				DELETE FROM notification_preferences WHERE user_id IN
				    (SELECT id FROM users WHERE email LIKE 'concurrencia.pers.%@ejemplo.com')""");
		jdbc.update("DELETE FROM users WHERE email LIKE 'concurrencia.pers.%@ejemplo.com'");
		jdbc.update("DELETE FROM branches WHERE id = ?", sede);
	}

	@Test
	void dosMiembrosPorLaMismaFranjaSoloUnoLaObtiene() throws Exception {
		sede = jdbc.queryForObject(
				"INSERT INTO branches (name, slug) VALUES ('Sede Concurrencia Pers', 'concurrencia-pers') RETURNING id",
				UUID.class);
		plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('CONCURRENCIA_PERS', 'Concurrencia', 'TIME_BASED', 'MONTHS', 1, 'ALL_BRANCHES', 1) RETURNING id""",
				UUID.class);
		UUID admin = user("concurrencia.pers.admin@ejemplo.com");
		UUID profe = user("concurrencia.pers.profe@ejemplo.com");
		jdbc.update("INSERT INTO instructor_profiles (user_id, instructor_type) VALUES (?, 'EXTERNAL')", profe);
		jdbc.update("""
				INSERT INTO instructor_authorizations (instructor_user_id, branch_id, status, decided_by, decided_at)
				VALUES (?, ?, 'APPROVED', ?, now())""", profe, sede, admin);
		UUID ana = member("concurrencia.pers.ana@ejemplo.com", admin);
		UUID beto = member("concurrencia.pers.beto@ejemplo.com", admin);
		Instant startsAt = Instant.now().plus(Duration.ofDays(1));
		UUID franja = jdbc.queryForObject("""
				INSERT INTO instructor_slots (instructor_user_id, branch_id, starts_at, ends_at, price_cop)
				VALUES (?, ?, ?, ?, 1) RETURNING id""", UUID.class, profe, sede, Timestamp.from(startsAt),
				Timestamp.from(startsAt.plus(Duration.ofHours(1))));

		CyclicBarrier salida = new CyclicBarrier(2);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			Future<String> a = pool.submit(() -> attempt(salida, ana, franja));
			Future<String> b = pool.submit(() -> attempt(salida, beto, franja));
			assertThat(List.of(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS)))
					.containsExactlyInAnyOrder("OK", "SLOT_NOT_AVAILABLE");
		}
		finally {
			pool.shutdownNow();
		}
		assertThat(jdbc.queryForObject("SELECT count(*) FROM personal_bookings WHERE slot_id = ?", Integer.class, franja))
				.isEqualTo(1);
	}

	private String attempt(CyclicBarrier salida, UUID member, UUID slot) throws Exception {
		salida.await(10, TimeUnit.SECONDS);
		try {
			bookingService.request(member, slot);
			return "OK";
		}
		catch (ApiException ex) {
			return ex.getCode();
		}
	}

	private UUID user(String email) {
		return jdbc.queryForObject(
				"INSERT INTO users (email, password_hash, status) VALUES (?, 'hash-ficticio', 'ACTIVE') RETURNING id",
				UUID.class, email);
	}

	private UUID member(String email, UUID admin) {
		UUID id = user(email);
		jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", id, admin, sede);
		jdbc.update("""
				INSERT INTO memberships (user_id, plan_id, sold_at_branch_id, plan_name_snapshot, price_cop_snapshot,
				                         plan_snapshot, start_date, end_date, origin, registered_by)
				VALUES (?, ?, ?, 'Concurrencia', 1, '{"branchAccess": "ALL_BRANCHES"}'::jsonb, ?, ?, 'RECEPTION', ?)""", id,
				plan, sede, TODAY, TODAY.plusDays(29), admin);
		return id;
	}

}
