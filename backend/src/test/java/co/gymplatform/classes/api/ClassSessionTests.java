package co.gymplatform.classes.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.hamcrest.Matchers;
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
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.TestcontainersConfiguration;
import co.gymplatform.classes.application.ClassSessionGenerator;
import tools.jackson.databind.json.JsonMapper;

/** Sesiones generadas, noticia "clase nueva" y seccion Clases (Tarea 8B.3, parte 2). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class ClassSessionTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de sesiones";

	private static final ZoneId BOGOTA = ZoneId.of("America/Bogota");
	private static final LocalDate TODAY = LocalDate.now(BOGOTA);
	/** Siempre es futuro: la clase de manana a las 19:00 y la de 8 dias despues. */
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

	private UUID sedeCentro;
	private UUID sedeSur;
	private UUID gerente;
	private UUID rumba;
	private String tokenGerente;
	private String tokenAna;
	private String tokenBeto;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sedeCentro = insertBranch("Sede Centro Sesiones", "centro-sesiones", "ACTIVE");
		sedeSur = insertBranch("Sede Sur Sesiones", "sur-sesiones", "ACTIVE");
		gerente = createUser("gerente@ejemplo.com", "9700000001", "gerente_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code) VALUES (?, 'GYM_ADMIN')", gerente);
		// Ana entrena en Centro; igual ve la noticia y el horario de Sur.
		UUID ana = createUser("ana@ejemplo.com", "9700000002", "ana_1");
		makeActiveMember(ana, sedeCentro);
		createUser("beto@ejemplo.com", "9700000003", "beto_2");
		tokenGerente = login("gerente@ejemplo.com");
		tokenAna = login("ana@ejemplo.com");
		tokenBeto = login("beto@ejemplo.com");
		rumba = jdbc.queryForObject("INSERT INTO class_types (name) VALUES ('Rumba Sesiones') RETURNING id", UUID.class);
	}

	// ---------------------------------------------------------------- ayudas

	private ResultActions postJson(String path, Object body, String bearer) throws Exception {
		var request = post(path).contentType(MediaType.APPLICATION_JSON).content(jsonMapper.writeValueAsString(body));
		if (bearer != null) {
			request.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer);
		}
		return mockMvc.perform(request);
	}

	private ResultActions getAs(String path, String bearer) throws Exception {
		return mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer));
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
		postJson("/api/v1/auth/register", body, null).andExpect(status().isAccepted());
		jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = now() WHERE email = ?", email);
		return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
	}

	private void makeActiveMember(UUID userId, UUID homeBranch) {
		UUID plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_S', 'Mensual Sesiones', 'TIME_BASED', 'MONTHS', 1, 'HOME_BRANCH', 90000) RETURNING id""",
				UUID.class);
		jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", userId, gerente, homeBranch);
		jdbc.update("""
				INSERT INTO memberships (user_id, plan_id, sold_at_branch_id, home_branch_id, plan_name_snapshot,
				                         price_cop_snapshot, plan_snapshot, start_date, end_date, origin, registered_by)
				VALUES (?, ?, ?, ?, 'Mensual', 90000, '{"branchAccess": "HOME_BRANCH"}'::jsonb, ?, ?, 'RECEPTION', ?)""",
				userId, plan, homeBranch, homeBranch, TODAY, TODAY.plusDays(29), gerente);
	}

	private String login(String email) throws Exception {
		String json = postJson("/api/v1/auth/login", Map.of("email", email, "password", PASSWORD), null)
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("accessToken").asString();
	}

	private UUID insertBranch(String name, String slug, String status) {
		return jdbc.queryForObject("INSERT INTO branches (name, slug, status) VALUES (?, ?, ?) RETURNING id",
				UUID.class, name, slug, status);
	}

	/** Horario de Rumba en Sur, el dia de la semana de manana a las 19:00, 20 cupos. */
	private UUID createTomorrowSchedule() throws Exception {
		Map<String, Object> body = new HashMap<>();
		body.put("classTypeId", rumba);
		body.put("branchId", sedeSur);
		body.put("dayOfWeek", TOMORROW.getDayOfWeek().getValue());
		body.put("startTime", "19:00");
		body.put("durationMinutes", 60);
		body.put("capacity", 20);
		String json = postJson("/api/v1/admin/class-schedules", body, tokenGerente).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return UUID.fromString(jsonMapper.readTree(json).get("id").asString());
	}

	private int sessionsOf(UUID scheduleId) {
		return jdbc.queryForObject("SELECT count(*) FROM class_sessions WHERE schedule_id = ?", Integer.class,
				scheduleId);
	}

	/** Horario insertado directamente (para casos que la API no permite crear). */
	private UUID insertSchedule(UUID branch, LocalDate validFrom, LocalDate validUntil) {
		return jdbc.queryForObject("""
				INSERT INTO class_schedules (class_type_id, branch_id, day_of_week, start_time, duration_minutes,
				                             capacity, valid_from, valid_until, created_by)
				VALUES (?, ?, ?, '19:00', 60, 20, ?, ?, ?) RETURNING id""", UUID.class, rumba, branch,
				TOMORROW.getDayOfWeek().getValue(), validFrom, validUntil, gerente);
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void crearUnHorarioGeneraLasSesionesDeLasProximasDosSemanas() throws Exception {
		UUID horario = createTomorrowSchedule();

		assertThat(sessionsOf(horario)).isEqualTo(2);
		Map<String, Object> first = jdbc.queryForMap("""
				SELECT starts_at, ends_at, capacity, reserved_count, branch_id, status FROM class_sessions
				WHERE schedule_id = ? ORDER BY starts_at LIMIT 1""", horario);
		OffsetDateTime expected = TOMORROW.atTime(LocalTime.of(19, 0)).atZone(BOGOTA).toOffsetDateTime();
		assertThat(((java.sql.Timestamp) first.get("starts_at")).toInstant()).isEqualTo(expected.toInstant());
		assertThat(((java.sql.Timestamp) first.get("ends_at")).toInstant())
				.isEqualTo(expected.plusMinutes(60).toInstant());
		assertThat(((Number) first.get("capacity")).intValue()).isEqualTo(20);
		assertThat(((Number) first.get("reserved_count")).intValue()).isZero();
		assertThat(first.get("branch_id")).isEqualTo(sedeSur);
		assertThat(first.get("status")).isEqualTo("SCHEDULED");
	}

	@Test
	void generarOtraVezNoDuplicaSesiones() throws Exception {
		UUID horario = createTomorrowSchedule();

		generator.generateAll();
		generator.generateAll();

		assertThat(sessionsOf(horario)).isEqualTo(2);
	}

	@Test
	void generarTodoIgnoraSedesInactivasYHorariosVencidos() {
		UUID cerrada = insertBranch("Sede Cerrada Sesiones", "cerrada-sesiones", "INACTIVE");
		UUID enSedeCerrada = insertSchedule(cerrada, TODAY, null);
		UUID vencido = insertSchedule(sedeSur, TODAY.minusDays(30), TODAY.minusDays(1));
		UUID vigente = insertSchedule(sedeCentro, TODAY, null);

		generator.generateAll();

		assertThat(sessionsOf(enSedeCerrada)).isZero();
		assertThat(sessionsOf(vencido)).isZero();
		assertThat(sessionsOf(vigente)).isEqualTo(2);
	}

	@Test
	void alAbrirUnaClaseTodosLosMiembrosVenUnaSolaNoticiaConLaSede() throws Exception {
		UUID horario = createTomorrowSchedule();

		getAs("/api/v1/news", tokenAna)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].title").value("Nueva clase: Rumba Sesiones"))
				.andExpect(jsonPath("$.items[0].source").value("CLASS_OPENED"))
				.andExpect(jsonPath("$.items[0].branchName").value("Sede Sur Sesiones"))
				.andExpect(jsonPath("$.items[0].body", Matchers.containsString("a las 19:00 en Sede Sur Sesiones")))
				.andExpect(jsonPath("$.items[0].body", Matchers.containsString("Cupos por clase: 20")));
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM news_posts WHERE source = 'CLASS_OPENED' AND source_ref = ?", Integer.class,
				horario)).isEqualTo(1);
	}

	@Test
	void unMiembroVeLasClasesDeLaSemanaConLosCuposDisponibles() throws Exception {
		createTomorrowSchedule();

		getAs("/api/v1/classes?branchId=" + sedeSur, tokenAna)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].classTypeName").value("Rumba Sesiones"))
				.andExpect(jsonPath("$[0].branchName").value("Sede Sur Sesiones"))
				.andExpect(jsonPath("$[0].date").value(TOMORROW.toString()))
				.andExpect(jsonPath("$[0].startTime").value("19:00"))
				.andExpect(jsonPath("$[0].durationMinutes").value(60))
				.andExpect(jsonPath("$[0].availableSpots").value(20))
				.andExpect(jsonPath("$[0].status").value("SCHEDULED"))
				.andExpect(jsonPath("$[0].instructorId").doesNotExist());

		// La semana siguiente trae la otra sesion.
		getAs("/api/v1/classes?branchId=" + sedeSur + "&from=" + TOMORROW.plusDays(7), tokenAna)
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].date").value(TOMORROW.plusDays(7).toString()));
	}

	@Test
	void sinMembresiaNoSeVeElHorarioYUnaSedeInexistenteDa404() throws Exception {
		createTomorrowSchedule();

		getAs("/api/v1/classes?branchId=" + sedeSur, tokenBeto)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("MEMBERSHIP_REQUIRED"));
		getAs("/api/v1/classes?branchId=" + UUID.randomUUID(), tokenAna)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("BRANCH_NOT_FOUND"));
		getAs("/api/v1/classes?branchId=" + sedeSur + "&from=" + TODAY.plusDays(30), tokenAna)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("DATE_OUT_OF_RANGE"));
	}

}
