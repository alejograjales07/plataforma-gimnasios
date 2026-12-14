package co.gymplatform.social.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.TestcontainersConfiguration;
import tools.jackson.databind.json.JsonMapper;

/** Publicaciones de miembros y muro (Tarea 8.6). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class PostTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de publicaciones";

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	private MockMvc mockMvc;

	private UUID sede;
	private UUID plan;
	private UUID empleado;
	private UUID anaId;
	private UUID betoId;
	private String ana;
	private String beto;
	private String carla;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sede = jdbc.queryForObject(
				"INSERT INTO branches (name, slug, status) VALUES ('Sede Muro', 'sede-muro', 'ACTIVE') RETURNING id",
				UUID.class);
		plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_P', 'Mensual Muro', 'TIME_BASED', 'MONTHS', 1, 'ALL_BRANCHES', 90000) RETURNING id""",
				UUID.class);
		empleado = createUser("taquilla@ejemplo.com", "9600000001", "taquilla_1");
		anaId = createUser("ana@ejemplo.com", "9600000002", "ana_1");
		betoId = createUser("beto@ejemplo.com", "9600000003", "beto_2");
		UUID carlaId = createUser("carla@ejemplo.com", "9600000004", "carla_3");
		makeActiveMember(anaId);
		makeActiveMember(betoId);
		makeActiveMember(carlaId);
		// Ana y Beto son amigos; Carla no es amiga de nadie.
		jdbc.update("""
				INSERT INTO friendships (requester_id, addressee_id, status, responded_at)
				VALUES (?, ?, 'ACCEPTED', now())""", anaId, betoId);
		ana = login("ana@ejemplo.com");
		beto = login("beto@ejemplo.com");
		carla = login("carla@ejemplo.com");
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
				VALUES (?, 'VERIFIED', ?, now(), ?)""", userId, empleado, sede);
		LocalDate today = LocalDate.now(ZoneId.of("America/Bogota"));
		jdbc.update("""
				INSERT INTO memberships (user_id, plan_id, sold_at_branch_id, plan_name_snapshot, price_cop_snapshot,
				                         plan_snapshot, start_date, end_date, origin, registered_by)
				VALUES (?, ?, ?, 'Mensual', 90000, '{"branchAccess": "ALL_BRANCHES"}'::jsonb, ?, ?, 'RECEPTION', ?)""",
				userId, plan, sede, today, today.plusDays(29), empleado);
	}

	private String login(String email) throws Exception {
		String json = postJson("/api/v1/auth/login", Map.of("email", email, "password", PASSWORD), null)
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("accessToken").asString();
	}

	private ResultActions getAs(String path, String bearer) throws Exception {
		return mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer));
	}

	private String publish(String text, String bearer) throws Exception {
		String json = postJson("/api/v1/posts", Map.of("body", text), bearer).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("id").asString();
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void unaPublicacionLaVenElAutorYSusAmigosNoLosDemas() throws Exception {
		String id = publish("Hoy hice pierna 💪", ana);

		getAs("/api/v1/feed", ana)
				.andExpect(jsonPath("$.items[0].body").value("Hoy hice pierna 💪"))
				.andExpect(jsonPath("$.items[0].mine").value(true))
				.andExpect(jsonPath("$.items[0].authorId").doesNotExist());
		getAs("/api/v1/feed", beto)
				.andExpect(jsonPath("$.items[0].authorAlias").value("ana_1"))
				.andExpect(jsonPath("$.items[0].mine").value(false));
		getAs("/api/v1/feed", carla).andExpect(jsonPath("$.items.length()").value(0));

		getAs("/api/v1/posts/" + id, beto).andExpect(status().isOk());
		getAs("/api/v1/posts/" + id, carla)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
	}

	@Test
	void soloSePublicaUnaVezAlDiaYBorrarNoDevuelveElCupo() throws Exception {
		String id = publish("Primera", ana);

		postJson("/api/v1/posts", Map.of("body", "Segunda"), ana)
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("DAILY_LIMIT_REACHED"));

		mockMvc.perform(delete("/api/v1/posts/" + id).header(HttpHeaders.AUTHORIZATION, "Bearer " + ana))
				.andExpect(status().isNoContent());
		postJson("/api/v1/posts", Map.of("body", "Tercera"), ana).andExpect(status().isTooManyRequests());
	}

	@Test
	void loPublicadoAyerNoCuentaParaElCupoDeHoy() throws Exception {
		jdbc.update("INSERT INTO posts (author_id, body, created_at) VALUES (?, 'Ayer', now() - interval '1 day')", anaId);

		postJson("/api/v1/posts", Map.of("body", "Hoy"), ana).andExpect(status().isCreated());
	}

	@Test
	void soloElAutorEditaYQuedaMarcadaComoEditada() throws Exception {
		String id = publish("Texto con eror", ana);

		mockMvc.perform(put("/api/v1/posts/" + id).header(HttpHeaders.AUTHORIZATION, "Bearer " + ana)
				.contentType(MediaType.APPLICATION_JSON).content("{\"body\": \"Texto con error\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.body").value("Texto con error"))
				.andExpect(jsonPath("$.edited").value(true));

		mockMvc.perform(put("/api/v1/posts/" + id).header(HttpHeaders.AUTHORIZATION, "Bearer " + beto)
				.contentType(MediaType.APPLICATION_JSON).content("{\"body\": \"Hackeado\"}"))
				.andExpect(status().isNotFound());
		mockMvc.perform(put("/api/v1/posts/" + id).header(HttpHeaders.AUTHORIZATION, "Bearer " + ana)
				.contentType(MediaType.APPLICATION_JSON).content("{\"body\": \"" + "x".repeat(1001) + "\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("TEXT_TOO_LONG"));
	}

	@Test
	void unaPublicacionBorradaDesapareceParaTodos() throws Exception {
		String id = publish("Me arrepentí", ana);

		mockMvc.perform(delete("/api/v1/posts/" + id).header(HttpHeaders.AUTHORIZATION, "Bearer " + beto))
				.andExpect(status().isNotFound());
		mockMvc.perform(delete("/api/v1/posts/" + id).header(HttpHeaders.AUTHORIZATION, "Bearer " + ana))
				.andExpect(status().isNoContent());

		getAs("/api/v1/feed", beto).andExpect(jsonPath("$.items.length()").value(0));
		getAs("/api/v1/posts/" + id, ana).andExpect(status().isNotFound());
		// El texto se conserva para atender reportes (borrado logico).
		assertThat(jdbc.queryForObject("SELECT body FROM posts WHERE id = ?::uuid", String.class, id))
				.isEqualTo("Me arrepentí");
	}

	@Test
	void siDejanDeSerAmigosYaNoSeVen() throws Exception {
		publish("Solo para amigos", ana);

		mockMvc.perform(put("/api/v1/me/blocks/ana_1").header(HttpHeaders.AUTHORIZATION, "Bearer " + beto))
				.andExpect(status().isNoContent());

		getAs("/api/v1/feed", beto).andExpect(jsonPath("$.items.length()").value(0));
		getAs("/api/v1/members/ana_1/posts", beto).andExpect(status().isNotFound());
	}

	@Test
	void siUnAmigoSeVenceSusPublicacionesSiguenVisibles() throws Exception {
		jdbc.update("INSERT INTO posts (author_id, body) VALUES (?, 'Mi último entreno del mes')", betoId);
		LocalDate today = LocalDate.now(ZoneId.of("America/Bogota"));
		jdbc.update("UPDATE memberships SET start_date = ?, end_date = ? WHERE user_id = ?", today.minusDays(40),
				today.minusDays(11), betoId);

		getAs("/api/v1/feed", ana).andExpect(jsonPath("$.items[0].body").value("Mi último entreno del mes"));
		// Beto, vencido, sigue en la comunidad (Diseno 10, seccion 9)...
		getAs("/api/v1/feed", beto).andExpect(status().isOk());
		// ...hasta que el gimnasio exija membresia vigente.
		jdbc.update("""
				INSERT INTO gym_settings (id, name, community_requires_active_membership)
				VALUES (1, 'Gimnasio Muro', true)
				ON CONFLICT (id) DO UPDATE SET community_requires_active_membership = true""");
		getAs("/api/v1/feed", beto)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("MEMBERSHIP_REQUIRED"));
	}

	@Test
	void lasPublicacionesDeUnPerfilSoloLasVenSusAmigos() throws Exception {
		publish("En mi perfil", ana);

		getAs("/api/v1/members/ana_1/posts", beto).andExpect(jsonPath("$.items.length()").value(1));
		getAs("/api/v1/members/ana_1/posts", carla).andExpect(jsonPath("$.items.length()").value(0));
		getAs("/api/v1/members/ana_1/posts", ana).andExpect(jsonPath("$.items[0].mine").value(true));
	}

	@Test
	void unaPublicacionOcultaPorModeracionSoloLaVeSuAutorYNoSeEdita() throws Exception {
		String id = publish("Contenido reportado", ana);
		jdbc.update("""
				UPDATE posts SET status = 'HIDDEN_BY_MODERATION', hidden_at = now(), hidden_reason = 'Reportes'
				WHERE id = ?::uuid""", id);

		getAs("/api/v1/feed", beto).andExpect(jsonPath("$.items.length()").value(0));
		getAs("/api/v1/feed", ana).andExpect(jsonPath("$.items[0].status").value("HIDDEN_BY_MODERATION"));
		mockMvc.perform(put("/api/v1/posts/" + id).header(HttpHeaders.AUTHORIZATION, "Bearer " + ana)
				.contentType(MediaType.APPLICATION_JSON).content("{\"body\": \"Cambio\"}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("POST_HIDDEN"));
	}

}
