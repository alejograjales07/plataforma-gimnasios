package co.gymplatform.classes.infrastructure;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.TestcontainersConfiguration;

/**
 * Reglas que la BASE DE DATOS garantiza para clases grupales, instructores,
 * clases personalizadas y calificaciones (migraciones V13-V14). SQL directo a
 * proposito: se prueba el esquema, no el codigo Java. Cada prueba termina con
 * una sola sentencia que debe fallar.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class ClassesSchemaTests {

	private static final String INSERT_SLOT = """
			INSERT INTO instructor_slots (instructor_user_id, branch_id, starts_at, ends_at, price_cop)
			VALUES (?, ?, ?::timestamptz, ?::timestamptz, 50000) RETURNING id""";

	private static final String INSERT_BOOKING = """
			INSERT INTO personal_bookings (slot_id, member_id, instructor_user_id, price_cop_snapshot)
			VALUES (?, ?, ?, 50000)""";

	@Autowired
	private JdbcTemplate jdbc;

	private UUID sede;
	private UUID ana;
	private UUID beto;
	private UUID profe;
	private UUID sesion;
	private UUID franja;

	@BeforeEach
	void datosFicticios() {
		sede = jdbc.queryForObject(
				"INSERT INTO branches (name, slug) VALUES ('Sede Esquema Clases', 'sede-esquema-clases') RETURNING id",
				UUID.class);
		ana = insertUser("ana.clases@ejemplo.com");
		beto = insertUser("beto.clases@ejemplo.com");
		profe = insertUser("profe.clases@ejemplo.com");
		jdbc.update("INSERT INTO instructor_profiles (user_id, instructor_type) VALUES (?, 'EXTERNAL')", profe);

		UUID rumba = jdbc.queryForObject("INSERT INTO class_types (name) VALUES ('Rumba esquema') RETURNING id",
				UUID.class);
		UUID horario = jdbc.queryForObject("""
				INSERT INTO class_schedules (class_type_id, branch_id, day_of_week, start_time, duration_minutes,
				                             capacity, valid_from, created_by)
				VALUES (?, ?, 1, '19:00', 60, 1, '2026-11-01', ?) RETURNING id""", UUID.class, rumba, sede, profe);
		sesion = jdbc.queryForObject("""
				INSERT INTO class_sessions (schedule_id, class_type_id, branch_id, starts_at, ends_at, capacity)
				VALUES (?, ?, ?, '2026-11-09 19:00-05', '2026-11-09 20:00-05', 1) RETURNING id""", UUID.class, horario,
				rumba, sede);
		franja = insertSlot("2026-11-10 08:00-05", "2026-11-10 09:00-05");
	}

	private UUID insertUser(String email) {
		return jdbc.queryForObject(
				"INSERT INTO users (email, password_hash, status) VALUES (?, 'hash-ficticio', 'ACTIVE') RETURNING id",
				UUID.class, email);
	}

	private UUID insertSlot(String startsAt, String endsAt) {
		return jdbc.queryForObject(INSERT_SLOT, UUID.class, profe, sede, startsAt, endsAt);
	}

	private UUID completedBooking() {
		return jdbc.queryForObject("""
				INSERT INTO personal_bookings (slot_id, member_id, instructor_user_id, price_cop_snapshot, status,
				                               confirmed_at, outcome_at)
				VALUES (?, ?, ?, 50000, 'COMPLETED', now(), now()) RETURNING id""", UUID.class, franja, ana, profe);
	}

	private void expectViolation(String constraint, String sql, Object... args) {
		assertThatThrownBy(() -> jdbc.update(sql, args))
				.isInstanceOf(DataAccessException.class)
				.hasMessageContaining(constraint);
	}

	// --------------------------------------------------------- clases grupales

	@Test
	void unTipoDeClaseNoSeRepiteAunqueCambienLasMayusculas() {
		expectViolation("class_types_name_lower_uq", "INSERT INTO class_types (name) VALUES ('RUMBA ESQUEMA')");
	}

	@Test
	void cancelarUnHorarioExigeMotivo() {
		expectViolation("cs_cancellation_consistent",
				"UPDATE class_schedules SET status = 'CANCELLED', cancelled_at = now() WHERE branch_id = ?", sede);
	}

	@Test
	void nuncaHayMasReservasQueCupos() {
		jdbc.update("UPDATE class_sessions SET reserved_count = reserved_count + 1 WHERE id = ?", sesion);

		expectViolation("sessions_no_overbooking",
				"UPDATE class_sessions SET reserved_count = reserved_count + 1 WHERE id = ?", sesion);
	}

	@Test
	void unHorarioNoGeneraDosVecesLaMismaSesion() {
		expectViolation("sessions_schedule_start_uq", """
				INSERT INTO class_sessions (schedule_id, class_type_id, branch_id, starts_at, ends_at, capacity)
				SELECT schedule_id, class_type_id, branch_id, starts_at, ends_at, capacity FROM class_sessions WHERE id = ?""",
				sesion);
	}

	@Test
	void unaPersonaTieneUnaSolaReservaVigentePorSesion() {
		jdbc.update("""
				INSERT INTO class_reservations (session_id, user_id, status, cancelled_at)
				VALUES (?, ?, 'CANCELLED_BY_MEMBER', now())""", sesion, ana);
		jdbc.update("INSERT INTO class_reservations (session_id, user_id) VALUES (?, ?)", sesion, ana);

		expectViolation("class_reservations_active_uq",
				"INSERT INTO class_reservations (session_id, user_id) VALUES (?, ?)", sesion, ana);
	}

	@Test
	void soloSeMarcaAsistenciaDeReservasVigentes() {
		expectViolation("reservations_attendance_only_booked", """
				INSERT INTO class_reservations (session_id, user_id, status, cancelled_at, attendance,
				                                attendance_marked_by, attendance_marked_at)
				VALUES (?, ?, 'CANCELLED_BY_GYM', now(), 'ATTENDED', ?, now())""", sesion, ana, profe);
	}

	// ------------------------------------------------- clases personalizadas

	@Test
	void unInstructorNoEstaEnDosFranjasALaVez() {
		insertSlot("2026-11-10 09:00-05", "2026-11-10 10:00-05"); // contigua: permitida
		UUID cancelada = insertSlot("2026-11-10 11:00-05", "2026-11-10 12:00-05");
		jdbc.update("UPDATE instructor_slots SET status = 'CANCELLED', cancelled_at = now() WHERE id = ?", cancelada);
		insertSlot("2026-11-10 11:30-05", "2026-11-10 12:30-05"); // la cancelada no cuenta

		expectViolation("slots_no_overlap", INSERT_SLOT, profe, sede, "2026-11-10 08:30-05", "2026-11-10 09:30-05");
	}

	@Test
	void unaFranjaTieneUnaSolaReservaVigente() {
		jdbc.update("""
				INSERT INTO personal_bookings (slot_id, member_id, instructor_user_id, price_cop_snapshot, status, cancelled_at)
				VALUES (?, ?, ?, 50000, 'CANCELLED_BY_MEMBER', now())""", franja, ana, profe);
		jdbc.update(INSERT_BOOKING, franja, beto, profe);

		expectViolation("personal_bookings_slot_active_uq", INSERT_BOOKING, franja, ana, profe);
	}

	@Test
	void unInstructorNoSeReservaASiMismo() {
		expectViolation("pb_not_self", INSERT_BOOKING, franja, profe, profe);
	}

	@Test
	void siCancelaElInstructorDebeExplicarPorQue() {
		expectViolation("pb_cancellation_reason", """
				INSERT INTO personal_bookings (slot_id, member_id, instructor_user_id, price_cop_snapshot, status, cancelled_at)
				VALUES (?, ?, ?, 50000, 'CANCELLED_BY_INSTRUCTOR', now())""", franja, ana, profe);
	}

	// ------------------------------------------------------------ calificaciones

	@Test
	void laCalificacionVaDeUnaACincoMancuernas() {
		UUID reserva = completedBooking();

		expectViolation("ratings_score_valid",
				"INSERT INTO instructor_ratings (booking_id, member_id, instructor_user_id, score) VALUES (?, ?, ?, 6)",
				reserva, ana, profe);
	}

	@Test
	void unaClaseSeCalificaUnaSolaVez() {
		UUID reserva = completedBooking();
		jdbc.update("INSERT INTO instructor_ratings (booking_id, member_id, instructor_user_id, score) VALUES (?, ?, ?, 5)",
				reserva, ana, profe);

		expectViolation("instructor_ratings_pkey",
				"INSERT INTO instructor_ratings (booking_id, member_id, instructor_user_id, score) VALUES (?, ?, ?, 4)",
				reserva, ana, profe);
	}

}
