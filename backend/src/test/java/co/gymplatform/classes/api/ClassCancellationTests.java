package co.gymplatform.classes.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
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

/** Cancelaciones del gimnasio y cambio de instructor (Tarea 8B.5). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class ClassCancellationTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de cancelaciones";

	private static final ZoneId BOGOTA = ZoneId.of("America/Bogota");
	private static final LocalDate TODAY = LocalDate.now(BOGOTA);
	private static final LocalDate TOMORROW = TODAY.plusDays(1);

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
	private UUID gerente;
	private UUID profeUno;
	private UUID profeDos;
	private UUID profeCentro;
	private UUID horario;
	/** Sesion de manana (con la reserva de Ana) y la de la semana siguiente. */
	private UUID manana;
	private UUID semanaSiguiente;
	private UUID reservaAna;
	private String tokenGerente;
	private String tokenJefeCentro;
	private String tokenProfeUno;
	private String tokenProfeDos;
	private String tokenAna;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sedeSur = insertBranch("Sede Sur Cancelaciones", "sur-cancelaciones");
		UUID sedeCentro = insertBranch("Sede Centro Cancelaciones", "centro-cancelaciones");
		gerente = createUser("gerente@ejemplo.com", "9900000001", "gerente_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code) VALUES (?, 'GYM_ADMIN')", gerente);
		UUID jefeCentro = createUser("jefatura@ejemplo.com", "9900000002", "jefatura_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'BRANCH_ADMIN', ?)", jefeCentro,
				sedeCentro);
		profeUno = createUser("profe.uno@ejemplo.com", "9900000003", "profe_uno");
		profeDos = createUser("profe.dos@ejemplo.com", "9900000004", "profe_dos");
		instructor(profeUno, "Profe Carla", sedeSur);
		instructor(profeDos, "Profe Diego", sedeSur);
		profeCentro = jdbc.queryForObject("""
				INSERT INTO users (email, password_hash, status) VALUES ('profe.centro@ejemplo.com', 'hash-ficticio', 'ACTIVE')
				RETURNING id""", UUID.class);
		instructor(profeCentro, "Profe Elena", sedeCentro);
		UUID ana = createUser("ana@ejemplo.com", "9900000005", "ana_1");
		member(ana);

		tokenGerente = login("gerente@ejemplo.com");
		tokenJefeCentro = login("jefatura@ejemplo.com");
		tokenProfeUno = login("profe.uno@ejemplo.com");
		tokenProfeDos = login("profe.dos@ejemplo.com");
		tokenAna = login("ana@ejemplo.com");

		// Horario real (por la API): genera 2 sesiones y la noticia.
		UUID rumba = jdbc.queryForObject("INSERT INTO class_types (name) VALUES ('Rumba Cancelaciones') RETURNING id",
				UUID.class);
		Map<String, Object> body = new HashMap<>();
		body.put("classTypeId", rumba);
		body.put("branchId", sedeSur);
		body.put("instructorUserId", profeUno);
		body.put("dayOfWeek", TOMORROW.getDayOfWeek().getValue());
		body.put("startTime", "19:00");
		body.put("durationMinutes", 60);
		body.put("capacity", 10);
		horario = idOf(send(post("/api/v1/admin/class-schedules"), body, tokenGerente).andExpect(status().isCreated()));
		List<UUID> sesiones = jdbc.queryForList(
				"SELECT id FROM class_sessions WHERE schedule_id = ? ORDER BY starts_at", UUID.class, horario);
		manana = sesiones.get(0);
		semanaSiguiente = sesiones.get(1);
		reservaAna = idOf(send(post("/api/v1/classes/sessions/" + manana + "/reservations"), null, tokenAna)
				.andExpect(status().isCreated()));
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

	/** Instructor aprobado en esa sede (con su rol INSTRUCTOR alli). */
	private void instructor(UUID userId, String displayName, UUID branch) {
		jdbc.update("INSERT INTO instructor_profiles (user_id, instructor_type, display_name) VALUES (?, 'INTERNAL', ?)",
				userId, displayName);
		jdbc.update("""
				INSERT INTO instructor_authorizations (instructor_user_id, branch_id, status, decided_by, decided_at)
				VALUES (?, ?, 'APPROVED', ?, now())""", userId, branch, gerente);
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'INSTRUCTOR', ?)", userId, branch);
	}

	private void member(UUID userId) {
		UUID plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_C', 'Mensual Cancelaciones', 'TIME_BASED', 'MONTHS', 1, 'ALL_BRANCHES', 90000) RETURNING id""",
				UUID.class);
		jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", userId, gerente, sedeSur);
		jdbc.update("""
				INSERT INTO memberships (user_id, plan_id, sold_at_branch_id, plan_name_snapshot, price_cop_snapshot,
				                         plan_snapshot, start_date, end_date, origin, registered_by)
				VALUES (?, ?, ?, 'Mensual', 90000,
				        '{"branchAccess": "ALL_BRANCHES", "includesGroupClasses": true}'::jsonb, ?, ?, 'RECEPTION', ?)""",
				userId, plan, sedeSur, TODAY, TODAY.plusDays(29), gerente);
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

	private ResultActions cancelSession(UUID sessionId, String reason, String bearer) throws Exception {
		return send(post("/api/v1/admin/class-sessions/" + sessionId + "/cancel"),
				reason == null ? Map.of() : Map.of("reason", reason), bearer);
	}

	private ResultActions changeInstructor(UUID sessionId, UUID instructor, String bearer) throws Exception {
		Map<String, Object> body = new HashMap<>();
		body.put("instructorUserId", instructor);
		return send(put("/api/v1/admin/class-sessions/" + sessionId + "/instructor"), body, bearer);
	}

	private String statusOf(String table, UUID id) {
		return jdbc.queryForObject("SELECT status FROM " + table + " WHERE id = ?", String.class, id);
	}

	private int audits(String action) {
		return jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = ?", Integer.class, action);
	}

	// --------------------------------------------------- cancelar una sesion

	@Test
	void cancelarUnaSesionCancelaSusReservasYElMiembroVeElMotivo() throws Exception {
		cancelSession(manana, "Lunes festivo", tokenGerente)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CANCELLED"))
				.andExpect(jsonPath("$.cancellationReason").value("Lunes festivo"))
				.andExpect(jsonPath("$.reservedCount").value(0))
				.andExpect(jsonPath("$.cancelledReservations").value(1));
		assertThat(statusOf("class_reservations", reservaAna)).isEqualTo("CANCELLED_BY_GYM");
		assertThat(statusOf("class_sessions", semanaSiguiente)).isEqualTo("SCHEDULED");
		assertThat(audits("CLASS_SESSION_CANCELLED")).isEqualTo(1);

		send(get("/api/v1/me/class-reservations"), null, tokenAna)
				.andExpect(jsonPath("$[0].status").value("CANCELLED_BY_GYM"))
				.andExpect(jsonPath("$[0].sessionStatus").value("CANCELLED"))
				.andExpect(jsonPath("$[0].sessionCancellationReason").value("Lunes festivo"));
		send(get("/api/v1/classes?branchId=" + sedeSur), null, tokenAna)
				.andExpect(jsonPath("$[0].status").value("CANCELLED"))
				.andExpect(jsonPath("$[0].cancellationReason").value("Lunes festivo"));
		send(post("/api/v1/classes/sessions/" + manana + "/reservations"), null, tokenAna)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("SESSION_CANCELLED"));
		cancelSession(manana, "Otra vez", tokenGerente)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("SESSION_CANCELLED"));
	}

	@Test
	void cancelarExigeMotivoPermisoEnLaSedeYQueLaClaseNoHayaEmpezado() throws Exception {
		cancelSession(manana, null, tokenGerente)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		cancelSession(manana, "Sin permiso", tokenJefeCentro).andExpect(status().isForbidden());
		cancelSession(manana, "Sin permiso", tokenAna).andExpect(status().isForbidden());
		cancelSession(manana, "Sin permiso", tokenProfeUno).andExpect(status().isForbidden());

		Instant inicio = Instant.now().minus(Duration.ofMinutes(10));
		UUID enCurso = jdbc.queryForObject("""
				INSERT INTO class_sessions (schedule_id, class_type_id, branch_id, starts_at, ends_at, capacity)
				SELECT schedule_id, class_type_id, branch_id, ?, ?, capacity FROM class_sessions WHERE id = ?
				RETURNING id""", UUID.class, Timestamp.from(inicio), Timestamp.from(inicio.plus(Duration.ofHours(1))),
				manana);
		cancelSession(enCurso, "Tarde", tokenGerente)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("SESSION_STARTED"));
		assertThat(statusOf("class_reservations", reservaAna)).isEqualTo("BOOKED");
	}

	// ------------------------------------------------- cancelar un horario

	@Test
	void cancelarUnHorarioCancelaLasSesionesFuturasYRetiraLaNoticia() throws Exception {
		Instant inicio = Instant.now().minus(Duration.ofMinutes(10));
		UUID enCurso = jdbc.queryForObject("""
				INSERT INTO class_sessions (schedule_id, class_type_id, branch_id, starts_at, ends_at, capacity)
				SELECT schedule_id, class_type_id, branch_id, ?, ?, capacity FROM class_sessions WHERE id = ?
				RETURNING id""", UUID.class, Timestamp.from(inicio), Timestamp.from(inicio.plus(Duration.ofHours(1))),
				manana);
		send(get("/api/v1/news"), null, tokenAna).andExpect(jsonPath("$.items.length()").value(1));

		send(post("/api/v1/admin/class-schedules/" + horario + "/cancel"), Map.of("reason", "Ya no se dicta"),
				tokenGerente)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.schedule.status").value("CANCELLED"))
				.andExpect(jsonPath("$.cancelledSessions").value(2))
				.andExpect(jsonPath("$.cancelledReservations").value(1));

		assertThat(statusOf("class_sessions", manana)).isEqualTo("CANCELLED");
		assertThat(statusOf("class_sessions", semanaSiguiente)).isEqualTo("CANCELLED");
		assertThat(statusOf("class_sessions", enCurso)).isEqualTo("SCHEDULED");
		assertThat(statusOf("class_reservations", reservaAna)).isEqualTo("CANCELLED_BY_GYM");
		send(get("/api/v1/news"), null, tokenAna).andExpect(jsonPath("$.items.length()").value(0));
		assertThat(audits("CLASS_SCHEDULE_CANCELLED")).isEqualTo(1);

		// Un horario cancelado ya no genera sesiones.
		generator.generateAll();
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM class_sessions WHERE schedule_id = ? AND status = 'SCHEDULED' AND starts_at > now()",
				Integer.class, horario)).isZero();

		send(post("/api/v1/admin/class-schedules/" + horario + "/cancel"), Map.of("reason", "Otra vez"), tokenGerente)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("SCHEDULE_CANCELLED"));
		send(post("/api/v1/admin/class-schedules/" + horario + "/cancel"), Map.of("reason", "x"), tokenJefeCentro)
				.andExpect(status().isForbidden());
	}

	// ------------------------------------------------- cambio de instructor

	@Test
	void unReemplazoCambiaElInstructorDeUnaSolaSesionYQuienVeLosInscritos() throws Exception {
		changeInstructor(manana, profeDos, tokenGerente)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("SCHEDULED"))
				.andExpect(jsonPath("$.instructorName").value("Profe Diego"));
		assertThat(jdbc.queryForObject("SELECT instructor_user_id FROM class_sessions WHERE id = ?", UUID.class,
				semanaSiguiente)).isEqualTo(profeUno);
		assertThat(audits("CLASS_SESSION_INSTRUCTOR_CHANGED")).isEqualTo(1);

		send(get("/api/v1/classes?branchId=" + sedeSur), null, tokenAna)
				.andExpect(jsonPath("$[0].instructorName").value("Profe Diego"));
		String inscritos = "/api/v1/staff/class-sessions/" + manana + "/attendees";
		send(get(inscritos), null, tokenProfeDos).andExpect(status().isOk());
		send(get(inscritos), null, tokenProfeUno).andExpect(status().isForbidden());
	}

	@Test
	void elReemplazoDebeEstarAprobadoEnLaSedeYSePuedeDejarSinInstructor() throws Exception {
		changeInstructor(manana, profeCentro, tokenGerente)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INSTRUCTOR_NOT_APPROVED"));
		changeInstructor(manana, profeDos, tokenJefeCentro).andExpect(status().isForbidden());

		changeInstructor(manana, null, tokenGerente)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.instructorName").isEmpty());

		cancelSession(semanaSiguiente, "Festivo", tokenGerente).andExpect(status().isOk());
		changeInstructor(semanaSiguiente, profeDos, tokenGerente)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("SESSION_CANCELLED"));
	}

}
