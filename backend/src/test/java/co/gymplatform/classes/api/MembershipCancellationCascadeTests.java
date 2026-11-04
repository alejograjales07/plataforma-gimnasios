package co.gymplatform.classes.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.TestcontainersConfiguration;
import tools.jackson.databind.json.JsonMapper;

/** Anular una membresia cancela las reservas que ya no quedan cubiertas (Tarea 9.4, parte 2). */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class MembershipCancellationCascadeTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de anulacion";

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Bogota"));
	private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MINUTES);

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	private MockMvc mockMvc;

	private UUID sede;
	private UUID sesion;
	private UUID franja;
	private UUID reservaGrupal;
	private UUID reservaPersonal;
	/** Membresia vigente hoy y la renovacion ya pagada que empieza cuando termina. */
	private UUID actual;
	private UUID renovacion;
	private String tokenGerente;
	private String tokenAna;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sede = jdbc.queryForObject(
				"INSERT INTO branches (name, slug, status) VALUES ('Sede Anulacion', 'sede-anulacion', 'ACTIVE') RETURNING id",
				UUID.class);
		UUID gerente = createUser("gerente@ejemplo.com", "9970000001", "gerente_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code) VALUES (?, 'GYM_ADMIN')", gerente);
		UUID ana = createUser("ana@ejemplo.com", "9970000002", "ana_1");
		UUID plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_ANULACION', 'Mensual Anulacion', 'TIME_BASED', 'MONTHS', 1, 'ALL_BRANCHES', 90000) RETURNING id""",
				UUID.class);
		jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", ana, gerente, sede);
		actual = membership(ana, plan, gerente, TODAY, TODAY.plusDays(29));
		renovacion = membership(ana, plan, gerente, TODAY.plusDays(30), TODAY.plusDays(59));
		tokenGerente = login("gerente@ejemplo.com");
		tokenAna = login("ana@ejemplo.com");

		// Una clase grupal en 2 dias con la reserva de Ana.
		UUID tipo = jdbc.queryForObject("INSERT INTO class_types (name) VALUES ('Rumba Anulacion') RETURNING id",
				UUID.class);
		UUID horario = jdbc.queryForObject("""
				INSERT INTO class_schedules (class_type_id, branch_id, day_of_week, start_time, duration_minutes,
				                             capacity, valid_from, created_by)
				VALUES (?, ?, 1, '19:00', 60, 10, ?, ?) RETURNING id""", UUID.class, tipo, sede, TODAY, gerente);
		Instant enDosDias = NOW.plus(Duration.ofDays(2));
		sesion = jdbc.queryForObject("""
				INSERT INTO class_sessions (schedule_id, class_type_id, branch_id, starts_at, ends_at, capacity,
				                            reserved_count)
				VALUES (?, ?, ?, ?, ?, 10, 1) RETURNING id""", UUID.class, horario, tipo, sede,
				Timestamp.from(enDosDias), Timestamp.from(enDosDias.plus(Duration.ofHours(1))));
		reservaGrupal = jdbc.queryForObject(
				"INSERT INTO class_reservations (session_id, user_id) VALUES (?, ?) RETURNING id", UUID.class, sesion, ana);

		// Una clase personalizada en 3 dias, ya solicitada por Ana.
		UUID profe = jdbc.queryForObject("""
				INSERT INTO users (email, password_hash, status) VALUES ('profe.anulacion@ejemplo.com', 'hash-ficticio', 'ACTIVE')
				RETURNING id""", UUID.class);
		jdbc.update("INSERT INTO instructor_profiles (user_id, instructor_type) VALUES (?, 'EXTERNAL')", profe);
		Instant enTresDias = NOW.plus(Duration.ofDays(3));
		franja = jdbc.queryForObject("""
				INSERT INTO instructor_slots (instructor_user_id, branch_id, starts_at, ends_at, price_cop, status)
				VALUES (?, ?, ?, ?, 50000, 'BOOKED') RETURNING id""", UUID.class, profe, sede, Timestamp.from(enTresDias),
				Timestamp.from(enTresDias.plus(Duration.ofHours(1))));
		reservaPersonal = jdbc.queryForObject("""
				INSERT INTO personal_bookings (slot_id, member_id, instructor_user_id, price_cop_snapshot)
				VALUES (?, ?, ?, 50000) RETURNING id""", UUID.class, franja, ana, profe);
	}

	// ---------------------------------------------------------------- ayudas

	private ResultActions send(MockHttpServletRequestBuilder request, Object body, String bearer) throws Exception {
		if (body != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(jsonMapper.writeValueAsString(body));
		}
		if (bearer != null) {
			request.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer);
		}
		return mockMvc.perform(request);
	}

	private UUID createUser(String email, String document, String alias) throws Exception {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("email", email);
		body.put("password", PASSWORD);
		body.put("firstNames", "Persona");
		body.put("lastNames", "Prueba");
		body.put("documentType", "CC");
		body.put("documentNumber", document);
		body.put("birthDate", LocalDate.now().minusYears(30).toString());
		body.put("alias", alias);
		body.put("acceptedPolicyVersion", "2026-10");
		send(post("/api/v1/auth/register"), body, null).andExpect(status().isAccepted());
		jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = now() WHERE email = ?", email);
		return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
	}

	private UUID membership(UUID userId, UUID plan, UUID seller, LocalDate start, LocalDate end) {
		return jdbc.queryForObject("""
				INSERT INTO memberships (user_id, plan_id, sold_at_branch_id, plan_name_snapshot, price_cop_snapshot,
				                         plan_snapshot, start_date, end_date, origin, registered_by)
				VALUES (?, ?, ?, 'Mensual', 90000,
				        '{"branchAccess": "ALL_BRANCHES", "includesGroupClasses": true}'::jsonb, ?, ?, 'RECEPTION', ?)
				RETURNING id""", UUID.class, userId, plan, sede, start, end, seller);
	}

	private String login(String email) throws Exception {
		String json = send(post("/api/v1/auth/login"), Map.of("email", email, "password", PASSWORD), null)
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("accessToken").asString();
	}

	private ResultActions cancelMembership(UUID membershipId) throws Exception {
		return send(post("/api/v1/staff/memberships/" + membershipId + "/cancel"),
				Map.of("reason", "Registro duplicado"), tokenGerente);
	}

	private String statusOf(String table, UUID id) {
		return jdbc.queryForObject("SELECT status FROM " + table + " WHERE id = ?", String.class, id);
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void anularLaMembresiaVigenteCancelaLasReservasQueYaNoQuedanCubiertas() throws Exception {
		cancelMembership(actual).andExpect(status().isOk());

		assertThat(jdbc.queryForMap("SELECT status, cancellation_reason FROM class_reservations WHERE id = ?",
				reservaGrupal)).containsEntry("status", "CANCELLED_BY_GYM")
						.containsEntry("cancellation_reason", "Membresía anulada");
		assertThat(jdbc.queryForObject("SELECT reserved_count FROM class_sessions WHERE id = ?", Integer.class, sesion))
				.isZero();
		assertThat(statusOf("personal_bookings", reservaPersonal)).isEqualTo("CANCELLED_BY_GYM");
		assertThat(statusOf("instructor_slots", franja)).isEqualTo("OPEN");
		assertThat(jdbc.queryForObject("""
				SELECT after_data ->> 'cancelledClassReservations' FROM audit_logs
				WHERE action = 'CLASS_BOOKINGS_CANCELLED_BY_MEMBERSHIP' AND entity_id = ?""", String.class, actual))
				.isEqualTo("1");

		send(get("/api/v1/me/class-reservations"), null, tokenAna)
				.andExpect(jsonPath("$[0].status").value("CANCELLED_BY_GYM"))
				.andExpect(jsonPath("$[0].cancellationReason").value("Membresía anulada"))
				.andExpect(jsonPath("$[0].sessionStatus").value("SCHEDULED"));
	}

	@Test
	void siOtraMembresiaLasCubreNoSeTocaNada() throws Exception {
		// Se anula la renovacion (futura): la membresia actual sigue cubriendo las clases de esta semana.
		cancelMembership(renovacion).andExpect(status().isOk());

		assertThat(statusOf("class_reservations", reservaGrupal)).isEqualTo("BOOKED");
		assertThat(statusOf("personal_bookings", reservaPersonal)).isEqualTo("REQUESTED");
		assertThat(statusOf("instructor_slots", franja)).isEqualTo("BOOKED");
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM audit_logs WHERE action = 'CLASS_BOOKINGS_CANCELLED_BY_MEMBERSHIP'", Integer.class))
				.isZero();
	}

}
