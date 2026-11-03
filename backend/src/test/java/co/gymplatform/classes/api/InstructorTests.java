package co.gymplatform.classes.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
import tools.jackson.databind.json.JsonMapper;

/** Instructores: alta interna, solicitudes de externos, decisiones, revocacion y directorio (Tarea 8B.6). */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class InstructorTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de instructores";

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Bogota"));

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	private MockMvc mockMvc;

	private UUID sedeSur;
	private UUID sedeCentro;
	private UUID gerente;
	private UUID profe;
	private UUID externo;
	private UUID ana;
	private String tokenGerente;
	private String tokenJefeSur;
	private String tokenExterno;
	private String tokenAna;
	private String tokenBeto;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sedeSur = insertBranch("Sede Sur Instructores", "sur-instructores");
		sedeCentro = insertBranch("Sede Centro Instructores", "centro-instructores");
		gerente = createUser("gerente@ejemplo.com", "9910000001", "gerente_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code) VALUES (?, 'GYM_ADMIN')", gerente);
		UUID jefeSur = createUser("jefatura@ejemplo.com", "9910000002", "jefatura_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'BRANCH_ADMIN', ?)", jefeSur,
				sedeSur);
		profe = createUser("profe.uno@ejemplo.com", "9910000003", "profe_uno");
		externo = createUser("entrenador@ejemplo.com", "9910000004", "entrenador_1");
		ana = createUser("ana@ejemplo.com", "9910000005", "ana_1");
		member(ana);
		createUser("beto@ejemplo.com", "9910000006", "beto_2");

		tokenGerente = login("gerente@ejemplo.com");
		tokenJefeSur = login("jefatura@ejemplo.com");
		tokenExterno = login("entrenador@ejemplo.com");
		tokenAna = login("ana@ejemplo.com");
		tokenBeto = login("beto@ejemplo.com");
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

	private void member(UUID userId) {
		UUID plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_I', 'Mensual Instructores', 'TIME_BASED', 'MONTHS', 1, 'ALL_BRANCHES', 90000) RETURNING id""",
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

	private ResultActions apply(String bearer, List<UUID> branches) throws Exception {
		return send(post("/api/v1/me/instructor-applications"), Map.of("branchIds", branches, "displayName",
				"Entrenador Max", "specialties", "Boxeo", "bio", "Diez años de experiencia"), bearer);
	}

	private UUID authorizationOf(UUID instructor, UUID branch) {
		return jdbc.queryForObject("""
				SELECT id FROM instructor_authorizations WHERE instructor_user_id = ? AND branch_id = ?
				ORDER BY requested_at DESC, id DESC LIMIT 1""", UUID.class, instructor, branch);
	}

	private ResultActions decide(UUID authorization, String action, String reason, String bearer) throws Exception {
		return send(post("/api/v1/admin/instructor-authorizations/" + authorization + "/" + action),
				reason == null ? null : Map.of("reason", reason), bearer);
	}

	private int activeInstructorRoles(UUID userId, UUID branch) {
		return jdbc.queryForObject("""
				SELECT count(*) FROM user_roles WHERE user_id = ? AND role_code = 'INSTRUCTOR' AND branch_id = ?
				AND revoked_at IS NULL""", Integer.class, userId, branch);
	}

	private ResultActions createInternal(String emailOrAlias, UUID branch, String bearer) throws Exception {
		return send(post("/api/v1/admin/instructors"), Map.of("emailOrAlias", emailOrAlias, "branchId", branch,
				"displayName", "Profe Carla", "specialties", "Rumba"), bearer);
	}

	// ---------------------------------------------------------- alta interna

	@Test
	void unAdministradorDaDeAltaUnInstructorInternoSoloEnSuSede() throws Exception {
		createInternal("profe_uno", sedeSur, tokenJefeSur)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("APPROVED"))
				.andExpect(jsonPath("$.instructorType").value("INTERNAL"))
				.andExpect(jsonPath("$.alias").value("profe_uno"))
				.andExpect(jsonPath("$.branchName").value("Sede Sur Instructores"))
				.andExpect(jsonPath("$.documentNumber").doesNotExist());
		assertThat(activeInstructorRoles(profe, sedeSur)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'INSTRUCTOR_CREATED'",
				Integer.class)).isEqualTo(1);

		createInternal("profe_uno", sedeSur, tokenJefeSur)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("INSTRUCTOR_ALREADY_APPROVED"));
		createInternal("profe_uno", sedeCentro, tokenJefeSur).andExpect(status().isForbidden());
		createInternal("nadie@ejemplo.com", sedeSur, tokenJefeSur)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
		createInternal("jefatura_1", sedeSur, tokenJefeSur)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("CANNOT_DECIDE_OWN"));
		createInternal("profe_uno", sedeCentro, tokenAna).andExpect(status().isForbidden());
	}

	// ------------------------------------------------ solicitudes de externos

	@Test
	void unExternoSolicitaVariasSedesYCadaSedeDecidePorSeparado() throws Exception {
		apply(tokenExterno, List.of(sedeSur, sedeCentro))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.instructorType").value("EXTERNAL"))
				.andExpect(jsonPath("$.branches.length()").value(2))
				.andExpect(jsonPath("$.branches[0].status").value("PENDING"));
		apply(tokenExterno, List.of(sedeSur))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("INSTRUCTOR_REQUEST_EXISTS"));

		send(get("/api/v1/admin/instructor-authorizations?branchId=" + sedeSur), null, tokenJefeSur)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].alias").value("entrenador_1"))
				.andExpect(jsonPath("$[0].displayName").value("Entrenador Max"));
		send(get("/api/v1/admin/instructor-authorizations?branchId=" + sedeCentro), null, tokenJefeSur)
				.andExpect(status().isForbidden());

		UUID enSur = authorizationOf(externo, sedeSur);
		UUID enCentro = authorizationOf(externo, sedeCentro);
		decide(enSur, "approve", null, tokenJefeSur)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("APPROVED"));
		assertThat(activeInstructorRoles(externo, sedeSur)).isEqualTo(1);
		decide(enCentro, "approve", null, tokenJefeSur).andExpect(status().isForbidden());

		decide(enCentro, "reject", " ", tokenGerente)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		decide(enCentro, "reject", "Sin cupo de instructores", tokenGerente)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("REJECTED"));
		decide(enCentro, "approve", null, tokenGerente)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("AUTHORIZATION_NOT_PENDING"));
		assertThat(activeInstructorRoles(externo, sedeCentro)).isZero();

		send(get("/api/v1/me/instructor"), null, tokenExterno)
				.andExpect(jsonPath("$.branches[?(@.branchName == 'Sede Sur Instructores')].status").value("APPROVED"))
				.andExpect(jsonPath("$.branches[?(@.branchName == 'Sede Centro Instructores')].reason")
						.value("Sin cupo de instructores"));

		// Despues de un rechazo puede volver a intentarlo.
		apply(tokenExterno, List.of(sedeCentro)).andExpect(status().isCreated());
	}

	@Test
	void nadieDecideSobreSuPropiaSolicitud() throws Exception {
		apply(tokenJefeSur, List.of(sedeSur)).andExpect(status().isCreated());
		UUID propia = jdbc.queryForObject("""
				SELECT a.id FROM instructor_authorizations a JOIN users u ON u.id = a.instructor_user_id
				WHERE u.email = 'jefatura@ejemplo.com'""", UUID.class);

		decide(propia, "approve", null, tokenJefeSur)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("CANNOT_DECIDE_OWN"));
		decide(propia, "approve", null, tokenGerente).andExpect(status().isOk());
	}

	// ------------------------------------------------------------- revocar

	@Test
	void revocarQuitaElRolCancelaSusClasesPersonalizadasYLiberaLasGrupales() throws Exception {
		apply(tokenExterno, List.of(sedeSur)).andExpect(status().isCreated());
		UUID autorizacion = authorizationOf(externo, sedeSur);
		decide(autorizacion, "approve", null, tokenGerente).andExpect(status().isOk());

		Instant now = Instant.now().truncatedTo(ChronoUnit.MINUTES);
		UUID tipo = jdbc.queryForObject("INSERT INTO class_types (name) VALUES ('Boxeo Instructores') RETURNING id",
				UUID.class);
		UUID horario = jdbc.queryForObject("""
				INSERT INTO class_schedules (class_type_id, branch_id, instructor_user_id, day_of_week, start_time,
				                             duration_minutes, capacity, valid_from, created_by)
				VALUES (?, ?, ?, 1, '19:00', 60, 10, ?, ?) RETURNING id""", UUID.class, tipo, sedeSur, externo, TODAY,
				gerente);
		UUID sesion = jdbc.queryForObject("""
				INSERT INTO class_sessions (schedule_id, class_type_id, branch_id, instructor_user_id, starts_at, ends_at,
				                            capacity)
				VALUES (?, ?, ?, ?, ?, ?, 10) RETURNING id""", UUID.class, horario, tipo, sedeSur, externo,
				Timestamp.from(now.plus(Duration.ofDays(2))), Timestamp.from(now.plus(Duration.ofDays(2)).plus(Duration.ofHours(1))));
		slot(now.plus(Duration.ofDays(3)), "OPEN");
		UUID reservada = slot(now.plus(Duration.ofDays(4)), "BOOKED");
		UUID pasada = slot(now.minus(Duration.ofHours(3)), "OPEN");
		UUID reserva = jdbc.queryForObject("""
				INSERT INTO personal_bookings (slot_id, member_id, instructor_user_id, price_cop_snapshot)
				VALUES (?, ?, ?, 50000) RETURNING id""", UUID.class, reservada, ana, externo);

		decide(autorizacion, "revoke", null, tokenJefeSur).andExpect(status().isBadRequest());
		decide(autorizacion, "revoke", "Fin del convenio", tokenJefeSur)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.authorization.status").value("REVOKED"))
				.andExpect(jsonPath("$.cancelledPersonalBookings").value(1))
				.andExpect(jsonPath("$.cancelledSlots").value(2))
				.andExpect(jsonPath("$.groupSessionsWithoutInstructor").value(1));

		assertThat(activeInstructorRoles(externo, sedeSur)).isZero();
		assertThat(jdbc.queryForObject("SELECT instructor_user_id FROM class_sessions WHERE id = ?", UUID.class, sesion))
				.isNull();
		assertThat(jdbc.queryForObject("SELECT instructor_user_id FROM class_schedules WHERE id = ?", UUID.class,
				horario)).isNull();
		assertThat(jdbc.queryForMap("SELECT status, cancellation_reason FROM personal_bookings WHERE id = ?", reserva))
				.containsEntry("status", "CANCELLED_BY_GYM")
				.containsEntry("cancellation_reason", "Fin del convenio");
		assertThat(jdbc.queryForObject("SELECT status FROM instructor_slots WHERE id = ?", String.class, pasada))
				.isEqualTo("OPEN");

		decide(autorizacion, "revoke", "Otra vez", tokenJefeSur)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("AUTHORIZATION_NOT_APPROVED"));
		send(get("/api/v1/me/instructor"), null, tokenExterno)
				.andExpect(jsonPath("$.branches[0].status").value("REVOKED"))
				.andExpect(jsonPath("$.branches[0].reason").value("Fin del convenio"));
	}

	private UUID slot(Instant startsAt, String status) {
		return jdbc.queryForObject("""
				INSERT INTO instructor_slots (instructor_user_id, branch_id, starts_at, ends_at, price_cop, status)
				VALUES (?, ?, ?, ?, 50000, ?) RETURNING id""", UUID.class, externo, sedeSur, Timestamp.from(startsAt),
				Timestamp.from(startsAt.plus(Duration.ofHours(1))), status);
	}

	// ------------------------------------------------------- directorio y perfil

	@Test
	void losMiembrosVenSoloLosInstructoresAprobadosDeCadaSede() throws Exception {
		createInternal("profe_uno", sedeSur, tokenGerente).andExpect(status().isCreated());
		apply(tokenExterno, List.of(sedeSur, sedeCentro)).andExpect(status().isCreated());
		decide(authorizationOf(externo, sedeSur), "approve", null, tokenGerente).andExpect(status().isOk());

		send(get("/api/v1/instructors?branchId=" + sedeSur), null, tokenAna)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(2))
				.andExpect(jsonPath("$[0].displayName").value("Entrenador Max"))
				.andExpect(jsonPath("$[0].alias").value("entrenador_1"))
				.andExpect(jsonPath("$[0].typeLabel").value("Instructor externo"))
				.andExpect(jsonPath("$[0].branches[0]").value("Sede Sur Instructores"))
				.andExpect(jsonPath("$[0].branches.length()").value(1))
				.andExpect(jsonPath("$[0].instructorUserId").doesNotExist())
				.andExpect(jsonPath("$[1].displayName").value("Profe Carla"))
				.andExpect(jsonPath("$[1].typeLabel").value("Instructor del gimnasio"));
		// En Centro su solicitud sigue pendiente: no aparece.
		send(get("/api/v1/instructors?branchId=" + sedeCentro), null, tokenAna)
				.andExpect(jsonPath("$.length()").value(0));
		send(get("/api/v1/instructors?branchId=" + sedeSur), null, tokenBeto)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("MEMBERSHIP_REQUIRED"));
	}

	@Test
	void elInstructorEditaSuPerfilYQuienNoLoEsRecibe404() throws Exception {
		send(get("/api/v1/me/instructor"), null, tokenBeto)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("INSTRUCTOR_PROFILE_NOT_FOUND"));
		send(patch("/api/v1/me/instructor-profile"), Map.of("displayName", "Pirata"), tokenBeto)
				.andExpect(status().isNotFound());

		apply(tokenExterno, List.of(sedeSur)).andExpect(status().isCreated());
		send(patch("/api/v1/me/instructor-profile"), Map.of("displayName", "  Max Boxeo ", "specialties",
				"Boxeo y funcional"), tokenExterno)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.displayName").value("Max Boxeo"))
				.andExpect(jsonPath("$.specialties").value("Boxeo y funcional"))
				.andExpect(jsonPath("$.bio").isEmpty());
		send(patch("/api/v1/me/instructor-profile"), Map.of("displayName", "Max", "bio", "x".repeat(1001)),
				tokenExterno)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("TEXT_TOO_LONG"));
	}

}
