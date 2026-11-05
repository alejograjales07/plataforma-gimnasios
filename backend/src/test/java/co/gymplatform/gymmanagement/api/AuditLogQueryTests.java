package co.gymplatform.gymmanagement.api;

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

/** Consulta de la auditoria (Tarea 9.6). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class AuditLogQueryTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de bitacora";

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Bogota"));

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	private MockMvc mockMvc;

	private UUID sedeSur;
	private String tokenGerente;
	private String tokenJefeSur;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sedeSur = jdbc.queryForObject(
				"INSERT INTO branches (name, slug, status) VALUES ('Sede Sur Bitacora', 'sur-bitacora', 'ACTIVE') RETURNING id",
				UUID.class);
		UUID gerente = createUser("gerente@ejemplo.com", "9990000001", "gerente_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code) VALUES (?, 'GYM_ADMIN')", gerente);
		UUID jefeSur = createUser("jefatura@ejemplo.com", "9990000002", "jefatura_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'BRANCH_ADMIN', ?)", jefeSur,
				sedeSur);
		tokenGerente = login("gerente@ejemplo.com");
		tokenJefeSur = login("jefatura@ejemplo.com");

		Instant now = Instant.now();
		audit(gerente, "TEST_SEDE_CREADA", "branch", sedeSur, sedeSur, "{\"name\": \"Sur\"}", now.minus(Duration.ofDays(1)));
		audit(null, "TEST_OCULTO_SOLO", "post", UUID.randomUUID(), null, null, now.minus(Duration.ofHours(2)));
		audit(jefeSur, "TEST_NOTICIA", "news_post", UUID.randomUUID(), sedeSur, null, now.minus(Duration.ofDays(10)));
		for (int i = 0; i < 3; i++) {
			audit(gerente, "TEST_PAGINA", "membership", UUID.randomUUID(), null, null, now.minus(Duration.ofMinutes(i)));
		}
	}

	// ---------------------------------------------------------------- ayudas

	private void audit(UUID actor, String action, String entityType, UUID entityId, UUID branch, String after,
			Instant at) {
		jdbc.update("""
				INSERT INTO audit_logs (actor_user_id, action, entity_type, entity_id, branch_id, after_data, created_at)
				VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb), ?)""", actor, action, entityType, entityId, branch, after,
				Timestamp.from(at));
	}

	private ResultActions search(String query, String bearer) throws Exception {
		return mockMvc.perform(get("/api/v1/admin/audit-logs?" + query).header(HttpHeaders.AUTHORIZATION,
				"Bearer " + bearer));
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
		mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(body))).andExpect(status().isAccepted());
		jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = now() WHERE email = ?", email);
		return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
	}

	private String login(String email) throws Exception {
		String json = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("accessToken").asString();
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void filtraPorAccionActorYSedeConLosDatosGuardados() throws Exception {
		search("action=TEST_SEDE_CREADA", tokenGerente)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalItems").value(1))
				.andExpect(jsonPath("$.items[0].actorAlias").value("gerente_1"))
				.andExpect(jsonPath("$.items[0].entityType").value("branch"))
				.andExpect(jsonPath("$.items[0].branchName").value("Sede Sur Bitacora"))
				.andExpect(jsonPath("$.items[0].after.name").value("Sur"));

		String haceQuince = "from=" + TODAY.minusDays(15);
		search(haceQuince + "&actor=jefatura_1&action=TEST_NOTICIA", tokenGerente)
				.andExpect(jsonPath("$.totalItems").value(1));
		search(haceQuince + "&branchId=" + sedeSur + "&entityType=news_post", tokenGerente)
				.andExpect(jsonPath("$.totalItems").value(1))
				.andExpect(jsonPath("$.items[0].action").value("TEST_NOTICIA"));
		search("actor=nadie_existe", tokenGerente).andExpect(jsonPath("$.totalItems").value(0));
	}

	@Test
	void porDefectoMuestraLosUltimosSieteDias() throws Exception {
		search("action=TEST_NOTICIA", tokenGerente)
				.andExpect(jsonPath("$.totalItems").value(0))
				.andExpect(jsonPath("$.from").value(TODAY.minusDays(6).toString()))
				.andExpect(jsonPath("$.to").value(TODAY.toString()));
		search("action=TEST_NOTICIA&from=" + TODAY.minusDays(15), tokenGerente)
				.andExpect(jsonPath("$.totalItems").value(1));
	}

	@Test
	void lasAccionesDelSistemaSeVenComoSistemaYSePagina() throws Exception {
		search("action=TEST_OCULTO_SOLO", tokenGerente).andExpect(jsonPath("$.items[0].actorAlias").value("Sistema"));

		search("action=TEST_PAGINA&size=2", tokenGerente)
				.andExpect(jsonPath("$.items.length()").value(2))
				.andExpect(jsonPath("$.totalItems").value(3))
				.andExpect(jsonPath("$.totalPages").value(2));
		search("action=TEST_PAGINA&size=2&page=1", tokenGerente).andExpect(jsonPath("$.items.length()").value(1));
	}

	@Test
	void soloElAdministradorGeneralConsultaYConsultarNoDejaRastroNuevo() throws Exception {
		search("", tokenJefeSur).andExpect(status().isForbidden());
		search("from=" + TODAY.minusDays(100), tokenGerente)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("RANGE_TOO_LARGE"));
		search("from=" + TODAY + "&to=" + TODAY.minusDays(1), tokenGerente)
				.andExpect(jsonPath("$.code").value("RANGE_INVALID"));
		search("size=101", tokenGerente).andExpect(jsonPath("$.code").value("PAGE_INVALID"));

		Integer antes = jdbc.queryForObject("SELECT count(*) FROM audit_logs", Integer.class);
		search("", tokenGerente).andExpect(status().isOk());
		assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs", Integer.class)).isEqualTo(antes);
	}

}
