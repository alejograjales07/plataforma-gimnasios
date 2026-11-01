package co.gymplatform.moderation.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.TestcontainersConfiguration;
import tools.jackson.databind.json.JsonMapper;

/** Reportes y moderacion (Tarea 8.8). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class ModerationTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de moderacion";

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	private MockMvc mockMvc;

	private UUID sede;
	private UUID plan;
	private UUID gerente;
	private UUID anaId;
	private UUID betoId;
	private UUID publicacion;
	private String ana;
	private String beto;
	private String carla;
	private String dario;
	private String eva;
	private String moderador;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sede = jdbc.queryForObject(
				"INSERT INTO branches (name, slug, status) VALUES ('Sede Orden', 'sede-orden', 'ACTIVE') RETURNING id",
				UUID.class);
		plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_M', 'Mensual Orden', 'TIME_BASED', 'MONTHS', 1, 'ALL_BRANCHES', 90000) RETURNING id""",
				UUID.class);
		gerente = createUser("gerente@ejemplo.com", "9800000001", "gerente_1");
		UUID moderadorId = createUser("vigilante@ejemplo.com", "9800000002", "vigilante_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code) VALUES (?, 'MODERATOR')", moderadorId);
		anaId = createUser("ana@ejemplo.com", "9800000003", "ana_1");
		betoId = createUser("beto@ejemplo.com", "9800000004", "beto_2");
		UUID carlaId = createUser("carla@ejemplo.com", "9800000005", "carla_3");
		UUID darioId = createUser("dario@ejemplo.com", "9800000006", "dario_4");
		UUID evaId = createUser("eva@ejemplo.com", "9800000007", "eva_5");
		for (UUID id : new UUID[] { anaId, betoId, carlaId, darioId, evaId }) {
			makeActiveMember(id);
		}
		// Beto, Carla y Dario son amigos de Ana. Eva no.
		for (UUID amigo : new UUID[] { betoId, carlaId, darioId }) {
			jdbc.update("""
					INSERT INTO friendships (requester_id, addressee_id, status, responded_at)
					VALUES (?, ?, 'ACCEPTED', now())""", anaId, amigo);
		}
		publicacion = jdbc.queryForObject(
				"INSERT INTO posts (author_id, body) VALUES (?, 'Contenido polémico') RETURNING id", UUID.class, anaId);
		ana = login("ana@ejemplo.com");
		beto = login("beto@ejemplo.com");
		carla = login("carla@ejemplo.com");
		dario = login("dario@ejemplo.com");
		eva = login("eva@ejemplo.com");
		moderador = login("vigilante@ejemplo.com");
	}

	// ---------------------------------------------------------------- ayudas

	private ResultActions postJson(String path, Object body, String bearer) throws Exception {
		var request = MockMvcRequestBuilders.post(path).contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(body));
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
		postJson("/api/v1/auth/register", body, null).andExpect(status().isAccepted());
		jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = now() WHERE email = ?", email);
		return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
	}

	private void makeActiveMember(UUID userId) {
		jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", userId, gerente, sede);
		LocalDate today = LocalDate.now(ZoneId.of("America/Bogota"));
		jdbc.update("""
				INSERT INTO memberships (user_id, plan_id, sold_at_branch_id, plan_name_snapshot, price_cop_snapshot,
				                         plan_snapshot, start_date, end_date, origin, registered_by)
				VALUES (?, ?, ?, 'Mensual', 90000, '{"branchAccess": "ALL_BRANCHES"}'::jsonb, ?, ?, 'RECEPTION', ?)""",
				userId, plan, sede, today, today.plusDays(29), gerente);
	}

	private String login(String email) throws Exception {
		String json = postJson("/api/v1/auth/login", Map.of("email", email, "password", PASSWORD), null)
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("accessToken").asString();
	}

	private ResultActions getAs(String path, String bearer) throws Exception {
		return mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer));
	}

	private ResultActions reportPost(UUID postId, String bearer) throws Exception {
		Map<String, Object> body = new HashMap<>();
		body.put("targetType", "POST");
		body.put("targetId", postId);
		body.put("reason", "INAPPROPRIATE");
		return postJson("/api/v1/reports", body, bearer);
	}

	private String postStatus() {
		return jdbc.queryForObject("SELECT status FROM posts WHERE id = ?", String.class, publicacion);
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void tresReportesDePersonasDistintasOcultanLaPublicacion() throws Exception {
		reportPost(publicacion, beto).andExpect(status().isCreated());
		reportPost(publicacion, carla).andExpect(status().isCreated());
		assertThat(postStatus()).isEqualTo("VISIBLE");

		reportPost(publicacion, dario)
				.andExpect(status().isCreated())
				// Respuesta neutra: no dice que se oculto.
				.andExpect(jsonPath("$.message").value("Gracias. El equipo del gimnasio revisará tu reporte."));

		assertThat(postStatus()).isEqualTo("HIDDEN_BY_MODERATION");
		getAs("/api/v1/feed", beto).andExpect(jsonPath("$.items.length()").value(0));
		getAs("/api/v1/feed", ana).andExpect(jsonPath("$.items[0].status").value("HIDDEN_BY_MODERATION"));
		assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'CONTENT_AUTO_HIDDEN'",
				Integer.class)).isEqualTo(1);
	}

	@Test
	void noSeReportaLoQueNoSeVeNiDosVecesNiLoPropio() throws Exception {
		reportPost(publicacion, eva).andExpect(status().isNotFound());
		reportPost(publicacion, beto).andExpect(status().isCreated());
		reportPost(publicacion, beto).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ALREADY_REPORTED"));
		reportPost(publicacion, ana).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("SELF_REPORT"));
	}

	@Test
	void unModeradorRevisaLosReportesYRestauraLaPublicacion() throws Exception {
		reportPost(publicacion, beto);
		reportPost(publicacion, carla);
		reportPost(publicacion, dario);

		getAs("/api/v1/admin/moderation/reports", moderador)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(3))
				.andExpect(jsonPath("$[0].targetType").value("POST"))
				.andExpect(jsonPath("$[0].contentBody").value("Contenido polémico"))
				.andExpect(jsonPath("$[0].authorAlias").value("ana_1"))
				.andExpect(jsonPath("$[0].contentStatus").value("HIDDEN_BY_MODERATION"));

		postJson("/api/v1/admin/moderation/posts/" + publicacion + "/restore", Map.of("note", "No incumple las normas"),
				moderador).andExpect(status().isNoContent());

		assertThat(postStatus()).isEqualTo("VISIBLE");
		getAs("/api/v1/feed", beto).andExpect(jsonPath("$.items.length()").value(1));
		getAs("/api/v1/admin/moderation/reports", moderador).andExpect(jsonPath("$.length()").value(0));
		getAs("/api/v1/admin/moderation/reports?status=DISMISSED", moderador).andExpect(jsonPath("$.length()").value(3));
		assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'CONTENT_RESTORED'", Integer.class))
				.isEqualTo(1);
	}

	@Test
	void unModeradorOcultaUnComentarioReportado() throws Exception {
		UUID comentario = jdbc.queryForObject(
				"INSERT INTO comments (post_id, author_id, body) VALUES (?, ?, 'Comentario ofensivo') RETURNING id",
				UUID.class, publicacion, betoId);
		Map<String, Object> body = new HashMap<>();
		body.put("targetType", "COMMENT");
		body.put("targetId", comentario);
		body.put("reason", "HARASSMENT");
		body.put("details", "Insulta a otra persona");
		postJson("/api/v1/reports", body, carla).andExpect(status().isCreated());

		postJson("/api/v1/admin/moderation/comments/" + comentario + "/hide", Map.of("reason", "Acoso"), moderador)
				.andExpect(status().isNoContent());

		getAs("/api/v1/posts/" + publicacion + "/comments", ana).andExpect(jsonPath("$.items.length()").value(0));
		getAs("/api/v1/admin/moderation/reports?status=RESOLVED", moderador)
				.andExpect(jsonPath("$[0].targetType").value("COMMENT"))
				.andExpect(jsonPath("$[0].details").value("Insulta a otra persona"));
		postJson("/api/v1/admin/moderation/comments/" + comentario + "/hide", Map.of("reason", "Otra vez"), moderador)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CONTENT_NOT_VISIBLE"));
	}

	@Test
	void unUsuarioRestringidoPuedeLeerPeroNoParticipar() throws Exception {
		postJson("/api/v1/admin/moderation/users/beto_2/restrict", Map.of("days", 3, "reason", "Spam repetido"), moderador)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.alias").value("beto_2"));

		getAs("/api/v1/feed", beto).andExpect(status().isOk());
		postJson("/api/v1/posts", Map.of("body", "Hola"), beto)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("USER_RESTRICTED"));
		postJson("/api/v1/posts/" + publicacion + "/comments", Map.of("body", "Hola"), beto)
				.andExpect(status().isForbidden());
		mockMvc.perform(put("/api/v1/posts/" + publicacion + "/like").header(HttpHeaders.AUTHORIZATION, "Bearer " + beto))
				.andExpect(status().isForbidden());
		postJson("/api/v1/friend-requests", Map.of("alias", "eva_5"), beto).andExpect(status().isForbidden());
		getAs("/api/v1/admin/moderation/restrictions", moderador).andExpect(jsonPath("$[0].alias").value("beto_2"));

		postJson("/api/v1/admin/moderation/users/beto_2/lift-restriction", Map.of(), moderador)
				.andExpect(status().isNoContent());
		postJson("/api/v1/posts", Map.of("body", "Ya puedo publicar"), beto).andExpect(status().isCreated());
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM audit_logs WHERE action IN ('USER_RESTRICTED', 'USER_RESTRICTION_LIFTED')",
				Integer.class)).isEqualTo(2);
	}

	@Test
	void reglasDeLaRestriccion() throws Exception {
		postJson("/api/v1/admin/moderation/users/vigilante_1/restrict", Map.of("days", 3, "reason", "x"), moderador)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("SELF_RESTRICTION"));
		postJson("/api/v1/admin/moderation/users/beto_2/restrict", Map.of("days", 91, "reason", "x"), moderador)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_DAYS"));
		postJson("/api/v1/admin/moderation/users/beto_2/lift-restriction", Map.of(), moderador)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NO_ACTIVE_RESTRICTION"));
	}

	@Test
	void soloModeradoresYAdministradoresGeneralesModeran() throws Exception {
		getAs("/api/v1/admin/moderation/reports", ana).andExpect(status().isForbidden());
		postJson("/api/v1/admin/moderation/posts/" + publicacion + "/hide", Map.of("reason", "x"), ana)
				.andExpect(status().isForbidden());

		UUID jefe = createUser("jefatura@ejemplo.com", "9800000008", "jefatura_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'BRANCH_ADMIN', ?)", jefe, sede);
		getAs("/api/v1/admin/moderation/reports", login("jefatura@ejemplo.com")).andExpect(status().isForbidden());

		jdbc.update("INSERT INTO user_roles (user_id, role_code) VALUES (?, 'GYM_ADMIN')", gerente);
		getAs("/api/v1/admin/moderation/reports", login("gerente@ejemplo.com")).andExpect(status().isOk());
	}

	@Test
	void seReportaAUnUsuarioYElModeradorDescartaElReporte() throws Exception {
		postJson("/api/v1/reports", Map.of("targetType", "USER", "alias", "ana_1", "reason", "SPAM"), eva)
				.andExpect(status().isCreated());
		String json = getAs("/api/v1/admin/moderation/reports", moderador)
				.andExpect(jsonPath("$[0].targetType").value("USER"))
				.andExpect(jsonPath("$[0].authorAlias").value("ana_1"))
				.andReturn().getResponse().getContentAsString();
		String id = jsonMapper.readTree(json).get(0).get("id").asString();

		postJson("/api/v1/admin/moderation/reports/" + id + "/dismiss", Map.of("note", "Sin pruebas"), moderador)
				.andExpect(status().isNoContent());
		getAs("/api/v1/admin/moderation/reports", moderador).andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void hayUnLimiteDe10ReportesPorDia() throws Exception {
		for (int i = 0; i < 10; i++) {
			UUID comentario = jdbc.queryForObject(
					"INSERT INTO comments (post_id, author_id, body) VALUES (?, ?, 'x') RETURNING id", UUID.class,
					publicacion, anaId);
			jdbc.update("INSERT INTO content_reports (reporter_id, comment_id, reason) VALUES (?, ?, 'SPAM')", betoId,
					comentario);
		}

		reportPost(publicacion, beto)
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("DAILY_LIMIT_REACHED"));
	}

}
