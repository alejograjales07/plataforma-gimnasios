package co.gymplatform.classes.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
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
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.TestcontainersConfiguration;
import tools.jackson.databind.json.JsonMapper;

/** Actividades y horarios de clases grupales (Tarea 8B.3, parte 1). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class ClassScheduleTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de horarios";

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Bogota"));

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	private MockMvc mockMvc;

	private UUID sedeCentro;
	private UUID sedeSur;
	private UUID profe;
	private String tokenGerente;
	private String tokenJefeSur;
	private String tokenAna;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sedeCentro = insertBranch("Sede Centro Horarios", "centro-horarios", "ACTIVE");
		sedeSur = insertBranch("Sede Sur Horarios", "sur-horarios", "ACTIVE");
		UUID gerente = createUser("gerente@ejemplo.com", "9600000001", "gerente_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code) VALUES (?, 'GYM_ADMIN')", gerente);
		UUID jefeSur = createUser("jefatura@ejemplo.com", "9600000002", "jefatura_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'BRANCH_ADMIN', ?)", jefeSur,
				sedeSur);
		createUser("ana@ejemplo.com", "9600000003", "ana_1");

		// Instructora aprobada SOLO en Centro.
		profe = jdbc.queryForObject("""
				INSERT INTO users (email, password_hash, status) VALUES ('profe@ejemplo.com', 'hash-ficticio', 'ACTIVE')
				RETURNING id""", UUID.class);
		jdbc.update("INSERT INTO instructor_profiles (user_id, instructor_type, display_name) VALUES (?, 'INTERNAL', 'Profe Carla')",
				profe);
		jdbc.update("""
				INSERT INTO instructor_authorizations (instructor_user_id, branch_id, status, decided_by, decided_at)
				VALUES (?, ?, 'APPROVED', ?, now())""", profe, sedeCentro, gerente);

		tokenGerente = login("gerente@ejemplo.com");
		tokenJefeSur = login("jefatura@ejemplo.com");
		tokenAna = login("ana@ejemplo.com");
	}

	// ---------------------------------------------------------------- ayudas

	private ResultActions send(String method, String path, Object body, String bearer) throws Exception {
		var request = switch (method) {
			case "PUT" -> put(path);
			case "GET" -> get(path);
			default -> post(path);
		};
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
		send("POST", "/api/v1/auth/register", body, null).andExpect(status().isAccepted());
		jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = now() WHERE email = ?", email);
		return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
	}

	private String login(String email) throws Exception {
		String json = send("POST", "/api/v1/auth/login", Map.of("email", email, "password", PASSWORD), null)
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("accessToken").asString();
	}

	private UUID insertBranch(String name, String slug, String status) {
		return jdbc.queryForObject("INSERT INTO branches (name, slug, status) VALUES (?, ?, ?) RETURNING id",
				UUID.class, name, slug, status);
	}

	private UUID createType(String name) throws Exception {
		String json = send("POST", "/api/v1/admin/class-types", Map.of("name", name), tokenGerente)
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return UUID.fromString(jsonMapper.readTree(json).get("id").asString());
	}

	private Map<String, Object> schedule(UUID type, UUID branch) {
		Map<String, Object> body = new HashMap<>();
		body.put("classTypeId", type);
		body.put("branchId", branch);
		body.put("dayOfWeek", 1);
		body.put("startTime", "19:00");
		body.put("durationMinutes", 60);
		body.put("capacity", 25);
		return body;
	}

	private ResultActions createSchedule(Map<String, Object> body, String bearer) throws Exception {
		return send("POST", "/api/v1/admin/class-schedules", body, bearer);
	}

	private int audits(String action) {
		return jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = ?", Integer.class, action);
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void unAdministradorDeSedeCreaActividadesYLosNombresNoSeRepiten() throws Exception {
		send("POST", "/api/v1/admin/class-types",
				Map.of("name", "  Rumbaterapia ", "description", "Baile y cardio"), tokenJefeSur)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.name").value("Rumbaterapia"))
				.andExpect(jsonPath("$.active").value(true));

		send("POST", "/api/v1/admin/class-types", Map.of("name", "RUMBATERAPIA"), tokenGerente)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CLASS_TYPE_NAME_TAKEN"));
		assertThat(audits("CLASS_TYPE_CREATED")).isEqualTo(1);
	}

	@Test
	void soloElAdministradorGeneralRenombraODesactivaUnaActividad() throws Exception {
		UUID spinning = createType("Spinning");

		send("PUT", "/api/v1/admin/class-types/" + spinning, Map.of("name", "Spinning Pro"), tokenJefeSur)
				.andExpect(status().isForbidden());
		send("POST", "/api/v1/admin/class-types/" + spinning + "/deactivate", null, tokenJefeSur)
				.andExpect(status().isForbidden());

		send("POST", "/api/v1/admin/class-types/" + spinning + "/deactivate", null, tokenGerente)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.active").value(false));
		assertThat(audits("CLASS_TYPE_DEACTIVATED")).isEqualTo(1);

		// Una actividad desactivada no admite horarios nuevos.
		createSchedule(schedule(spinning, sedeSur), tokenJefeSur)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("CLASS_TYPE_INACTIVE"));
	}

	@Test
	void unMiembroNoAdministraClases() throws Exception {
		UUID boxeo = createType("Boxeo");

		send("GET", "/api/v1/admin/class-types", null, tokenAna).andExpect(status().isForbidden());
		send("POST", "/api/v1/admin/class-types", Map.of("name", "Pirata"), tokenAna).andExpect(status().isForbidden());
		createSchedule(schedule(boxeo, sedeSur), tokenAna).andExpect(status().isForbidden());
		send("GET", "/api/v1/admin/class-schedules?branchId=" + sedeSur, null, tokenAna)
				.andExpect(status().isForbidden());
	}

	@Test
	void unAdministradorDeSedeProgramaSoloEnSuSede() throws Exception {
		UUID rumba = createType("Rumba");

		createSchedule(schedule(rumba, sedeSur), tokenJefeSur)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.classTypeName").value("Rumba"))
				.andExpect(jsonPath("$.branchName").value("Sede Sur Horarios"))
				.andExpect(jsonPath("$.dayOfWeek").value(1))
				.andExpect(jsonPath("$.startTime").value("19:00"))
				.andExpect(jsonPath("$.validFrom").value(TODAY.toString()))
				.andExpect(jsonPath("$.validUntil").isEmpty())
				.andExpect(jsonPath("$.status").value("ACTIVE"));

		createSchedule(schedule(rumba, sedeCentro), tokenJefeSur).andExpect(status().isForbidden());
		send("GET", "/api/v1/admin/class-schedules?branchId=" + sedeCentro, null, tokenJefeSur)
				.andExpect(status().isForbidden());

		send("GET", "/api/v1/admin/class-schedules?branchId=" + sedeSur, null, tokenJefeSur)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1));
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM audit_logs WHERE action = 'CLASS_SCHEDULE_CREATED' AND branch_id = ?", Integer.class,
				sedeSur)).isEqualTo(1);
	}

	@Test
	void elInstructorDebeEstarAprobadoEnEsaSede() throws Exception {
		UUID abdomen = createType("Abdomen");
		Map<String, Object> enSur = schedule(abdomen, sedeSur);
		enSur.put("instructorUserId", profe);
		createSchedule(enSur, tokenGerente)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INSTRUCTOR_NOT_APPROVED"));

		Map<String, Object> enCentro = schedule(abdomen, sedeCentro);
		enCentro.put("instructorUserId", profe);
		createSchedule(enCentro, tokenGerente)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.instructorName").value("Profe Carla"));
	}

	@Test
	void lasFechasYLosValoresSeValidan() throws Exception {
		UUID crossfit = createType("Crossfit");

		Map<String, Object> pasado = schedule(crossfit, sedeSur);
		pasado.put("validFrom", TODAY.minusDays(1).toString());
		createSchedule(pasado, tokenGerente).andExpect(jsonPath("$.code").value("VALID_FROM_IN_PAST"));

		Map<String, Object> alReves = schedule(crossfit, sedeSur);
		alReves.put("validFrom", TODAY.plusDays(10).toString());
		alReves.put("validUntil", TODAY.plusDays(3).toString());
		createSchedule(alReves, tokenGerente).andExpect(jsonPath("$.code").value("VALIDITY_INVALID"));

		Map<String, Object> sinCupos = schedule(crossfit, sedeSur);
		sinCupos.put("capacity", 0);
		createSchedule(sinCupos, tokenGerente)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

		Map<String, Object> diaOcho = schedule(crossfit, sedeSur);
		diaOcho.put("dayOfWeek", 8);
		createSchedule(diaOcho, tokenGerente).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

		UUID cerrada = insertBranch("Sede Cerrada Horarios", "cerrada-horarios", "INACTIVE");
		createSchedule(schedule(crossfit, cerrada), tokenGerente).andExpect(jsonPath("$.code").value("BRANCH_INACTIVE"));
	}

	@Test
	void unMismoHorarioNoSeProgramaDosVecesALaVez() throws Exception {
		UUID rumba = createType("Rumba");
		Map<String, Object> hastaLaProxima = schedule(rumba, sedeSur);
		hastaLaProxima.put("validUntil", TODAY.plusDays(7).toString());
		createSchedule(hastaLaProxima, tokenGerente).andExpect(status().isCreated());

		// Mismo dia, hora, actividad y sede con fechas que se cruzan: repetido.
		Map<String, Object> cruzado = schedule(rumba, sedeSur);
		cruzado.put("validFrom", TODAY.plusDays(3).toString());
		createSchedule(cruzado, tokenGerente)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("SCHEDULE_DUPLICATE"));

		// Otra hora, o cuando el anterior ya termino: permitido.
		Map<String, Object> otraHora = schedule(rumba, sedeSur);
		otraHora.put("startTime", "20:00");
		createSchedule(otraHora, tokenGerente).andExpect(status().isCreated());
		Map<String, Object> despues = schedule(rumba, sedeSur);
		despues.put("validFrom", TODAY.plusDays(8).toString());
		createSchedule(despues, tokenGerente).andExpect(status().isCreated());
	}

}
