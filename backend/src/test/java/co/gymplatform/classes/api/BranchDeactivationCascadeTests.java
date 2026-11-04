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
import java.util.HashMap;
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
import co.gymplatform.classes.application.ClassSessionGenerator;
import tools.jackson.databind.json.JsonMapper;

/** Desactivar una sede: impacto previo y cancelacion en cascada (Tarea 9.4, parte 1). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class BranchDeactivationCascadeTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de cierre de sede";

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Bogota"));
	private static final LocalDate TOMORROW = TODAY.plusDays(1);
	private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MINUTES);

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private ClassSessionGenerator generator;

	private MockMvc mockMvc;

	private UUID sedeSur;
	private UUID sedeCentro;
	private UUID gerente;
	private UUID profe;
	private UUID ana;
	private UUID horarioSur;
	private UUID horarioCentro;
	private UUID reservaGrupal;
	private UUID franjaPasada;
	private UUID reservaPersonal;
	private String tokenGerente;
	private String tokenJefeSur;
	private String tokenAna;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sedeSur = insertBranch("Sede Sur Cierre", "sur-cierre");
		sedeCentro = insertBranch("Sede Centro Cierre", "centro-cierre");
		gerente = createUser("gerente@ejemplo.com", "9960000001", "gerente_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code) VALUES (?, 'GYM_ADMIN')", gerente);
		UUID jefeSur = createUser("jefatura@ejemplo.com", "9960000002", "jefatura_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'BRANCH_ADMIN', ?)", jefeSur,
				sedeSur);
		profe = jdbc.queryForObject("""
				INSERT INTO users (email, password_hash, status) VALUES ('profe.cierre@ejemplo.com', 'hash-ficticio', 'ACTIVE')
				RETURNING id""", UUID.class);
		jdbc.update("INSERT INTO instructor_profiles (user_id, instructor_type, display_name) VALUES (?, 'EXTERNAL', 'Profe Carla')",
				profe);
		jdbc.update("""
				INSERT INTO instructor_authorizations (instructor_user_id, branch_id, status, decided_by, decided_at)
				VALUES (?, ?, 'APPROVED', ?, now())""", profe, sedeSur, gerente);
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'INSTRUCTOR', ?)", profe, sedeSur);
		ana = createUser("ana@ejemplo.com", "9960000003", "ana_1");
		member(ana);
		tokenGerente = login("gerente@ejemplo.com");
		tokenJefeSur = login("jefatura@ejemplo.com");
		tokenAna = login("ana@ejemplo.com");

		// Clases grupales: un horario en Sur (con instructor y una reserva) y otro en Centro.
		UUID rumba = jdbc.queryForObject("INSERT INTO class_types (name) VALUES ('Rumba Cierre') RETURNING id", UUID.class);
		horarioSur = schedule(rumba, sedeSur, profe);
		horarioCentro = schedule(rumba, sedeCentro, null);
		UUID manana = jdbc.queryForObject(
				"SELECT id FROM class_sessions WHERE schedule_id = ? ORDER BY starts_at LIMIT 1", UUID.class, horarioSur);
		reservaGrupal = idOf(send(post("/api/v1/classes/sessions/" + manana + "/reservations"), null, tokenAna)
				.andExpect(status().isCreated()));

		// Clases personalizadas en Sur: una franja libre, una reservada y una ya pasada.
		slot(NOW.plus(Duration.ofDays(3)), "OPEN");
		UUID reservada = slot(NOW.plus(Duration.ofDays(4)), "BOOKED");
		franjaPasada = slot(NOW.minus(Duration.ofHours(3)), "OPEN");
		reservaPersonal = jdbc.queryForObject("""
				INSERT INTO personal_bookings (slot_id, member_id, instructor_user_id, price_cop_snapshot)
				VALUES (?, ?, ?, 50000) RETURNING id""", UUID.class, reservada, ana, profe);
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

	private UUID idOf(ResultActions result) throws Exception {
		return UUID.fromString(jsonMapper.readTree(result.andReturn().getResponse().getContentAsString()).get("id")
				.asString());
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

	private void member(UUID userId) {
		UUID plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_CIERRE', 'Mensual Cierre', 'TIME_BASED', 'MONTHS', 1, 'ALL_BRANCHES', 90000) RETURNING id""",
				UUID.class);
		jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", userId, gerente, sedeCentro);
		jdbc.update("""
				INSERT INTO memberships (user_id, plan_id, sold_at_branch_id, plan_name_snapshot, price_cop_snapshot,
				                         plan_snapshot, start_date, end_date, origin, registered_by)
				VALUES (?, ?, ?, 'Mensual', 90000,
				        '{"branchAccess": "ALL_BRANCHES", "includesGroupClasses": true}'::jsonb, ?, ?, 'RECEPTION', ?)""",
				userId, plan, sedeCentro, TODAY, TODAY.plusDays(29), gerente);
	}

	private String login(String email) throws Exception {
		String json = send(post("/api/v1/auth/login"), Map.of("email", email, "password", PASSWORD), null)
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("accessToken").asString();
	}

	private UUID insertBranch(String name, String slug) {
		return jdbc.queryForObject("INSERT INTO branches (name, slug, status) VALUES (?, ?, 'ACTIVE') RETURNING id",
				UUID.class, name, slug);
	}

	/** Horario por la API (genera 2 sesiones y la noticia): manana a las 19:00. */
	private UUID schedule(UUID type, UUID branch, UUID instructor) throws Exception {
		Map<String, Object> body = new HashMap<>();
		body.put("classTypeId", type);
		body.put("branchId", branch);
		body.put("instructorUserId", instructor);
		body.put("dayOfWeek", TOMORROW.getDayOfWeek().getValue());
		body.put("startTime", "19:00");
		body.put("durationMinutes", 60);
		body.put("capacity", 10);
		return idOf(send(post("/api/v1/admin/class-schedules"), body, tokenGerente).andExpect(status().isCreated()));
	}

	private UUID slot(Instant startsAt, String status) {
		return jdbc.queryForObject("""
				INSERT INTO instructor_slots (instructor_user_id, branch_id, starts_at, ends_at, price_cop, status)
				VALUES (?, ?, ?, ?, 50000, ?) RETURNING id""", UUID.class, profe, sedeSur, Timestamp.from(startsAt),
				Timestamp.from(startsAt.plus(Duration.ofHours(1))), status);
	}

	private String statusOf(String table, UUID id) {
		return jdbc.queryForObject("SELECT status FROM " + table + " WHERE id = ?", String.class, id);
	}

	private ResultActions deactivate(UUID branch, String reason, String bearer) throws Exception {
		return send(post("/api/v1/admin/branches/" + branch + "/deactivate"),
				reason == null ? Map.of() : Map.of("reason", reason), bearer);
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void elImpactoMuestraLoQueSeCancelariaSinCambiarNada() throws Exception {
		send(get("/api/v1/admin/branches/" + sedeSur + "/deactivation-impact"), null, tokenGerente)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.branch.status").value("ACTIVE"))
				.andExpect(jsonPath("$.toCancel.classSchedules").value(1))
				.andExpect(jsonPath("$.toCancel.classSessions").value(2))
				.andExpect(jsonPath("$.toCancel.classReservations").value(1))
				.andExpect(jsonPath("$.toCancel.instructorSlots").value(2))
				.andExpect(jsonPath("$.toCancel.personalBookings").value(1))
				.andExpect(jsonPath("$.kept.approvedInstructors").value(1))
				.andExpect(jsonPath("$.kept.staffRoles").value(2));

		assertThat(statusOf("class_reservations", reservaGrupal)).isEqualTo("BOOKED");
		assertThat(statusOf("personal_bookings", reservaPersonal)).isEqualTo("REQUESTED");
		send(get("/api/v1/admin/branches/" + sedeSur + "/deactivation-impact"), null, tokenJefeSur)
				.andExpect(status().isForbidden());
	}

	@Test
	void desactivarExigeMotivoYCancelaTodoLoFuturoDeLaSede() throws Exception {
		deactivate(sedeSur, null, tokenGerente)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		deactivate(sedeSur, "Remodelación", tokenJefeSur).andExpect(status().isForbidden());

		deactivate(sedeSur, "Remodelación", tokenGerente)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.branch.status").value("INACTIVE"))
				.andExpect(jsonPath("$.cancelled.classSchedules").value(1))
				.andExpect(jsonPath("$.cancelled.classSessions").value(2))
				.andExpect(jsonPath("$.cancelled.classReservations").value(1))
				.andExpect(jsonPath("$.cancelled.instructorSlots").value(2))
				.andExpect(jsonPath("$.cancelled.personalBookings").value(1));

		assertThat(statusOf("class_schedules", horarioSur)).isEqualTo("CANCELLED");
		assertThat(statusOf("class_reservations", reservaGrupal)).isEqualTo("CANCELLED_BY_GYM");
		assertThat(jdbc.queryForMap("SELECT status, cancellation_reason FROM personal_bookings WHERE id = ?",
				reservaPersonal)).containsEntry("status", "CANCELLED_BY_GYM").containsEntry("cancellation_reason",
						"Remodelación");
		assertThat(statusOf("instructor_slots", franjaPasada)).isEqualTo("OPEN");
		// Lo que se conserva y lo de otras sedes no se toca.
		assertThat(jdbc.queryForObject("SELECT status FROM instructor_authorizations WHERE instructor_user_id = ?",
				String.class, profe)).isEqualTo("APPROVED");
		assertThat(statusOf("class_schedules", horarioCentro)).isEqualTo("ACTIVE");
		// La noticia de la clase de Sur se retira; la de Centro sigue.
		send(get("/api/v1/news"), null, tokenAna)
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].branchName").value("Sede Centro Cierre"));
		assertThat(jdbc.queryForObject("""
				SELECT after_data ->> 'reason' FROM audit_logs WHERE action = 'BRANCH_DEACTIVATED' AND entity_id = ?""",
				String.class, sedeSur)).isEqualTo("Remodelación");

		deactivate(sedeSur, "Otra vez", tokenGerente)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("BRANCH_ALREADY_INACTIVE"));
	}

	@Test
	void reactivarLaSedeNoRecuperaLoCancelado() throws Exception {
		deactivate(sedeSur, "Remodelación", tokenGerente).andExpect(status().isOk());

		send(post("/api/v1/admin/branches/" + sedeSur + "/activate"), null, tokenGerente)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("ACTIVE"));
		generator.generateAll();

		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM class_sessions WHERE schedule_id = ? AND status = 'SCHEDULED'", Integer.class,
				horarioSur)).isZero();
		assertThat(statusOf("class_reservations", reservaGrupal)).isEqualTo("CANCELLED_BY_GYM");
	}

}
