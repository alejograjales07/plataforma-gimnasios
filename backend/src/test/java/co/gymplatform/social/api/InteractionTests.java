package co.gymplatform.social.api;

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

/** Comentarios y "me gusta" (Tarea 8.7). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class InteractionTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de interacciones";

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
	private UUID publicacionDeAna;
	private UUID noticia;
	private String ana;
	private String beto;
	private String carla;
	private String tokenGerente;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sede = jdbc.queryForObject(
				"INSERT INTO branches (name, slug, status) VALUES ('Sede Charla', 'sede-charla', 'ACTIVE') RETURNING id",
				UUID.class);
		plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_I', 'Mensual Charla', 'TIME_BASED', 'MONTHS', 1, 'ALL_BRANCHES', 90000) RETURNING id""",
				UUID.class);
		gerente = createUser("gerente@ejemplo.com", "9700000001", "gerente_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code) VALUES (?, 'GYM_ADMIN')", gerente);
		anaId = createUser("ana@ejemplo.com", "9700000002", "ana_1");
		betoId = createUser("beto@ejemplo.com", "9700000003", "beto_2");
		UUID carlaId = createUser("carla@ejemplo.com", "9700000004", "carla_3");
		makeActiveMember(anaId);
		makeActiveMember(betoId);
		makeActiveMember(carlaId);
		jdbc.update("""
				INSERT INTO friendships (requester_id, addressee_id, status, responded_at)
				VALUES (?, ?, 'ACCEPTED', now())""", anaId, betoId);
		publicacionDeAna = jdbc.queryForObject(
				"INSERT INTO posts (author_id, body) VALUES (?, 'Hoy corrí 5 km') RETURNING id", UUID.class, anaId);
		noticia = jdbc.queryForObject(
				"INSERT INTO news_posts (title, body, published_by) VALUES ('Nueva clase', 'Rumba', ?) RETURNING id",
				UUID.class, gerente);
		ana = login("ana@ejemplo.com");
		beto = login("beto@ejemplo.com");
		carla = login("carla@ejemplo.com");
		tokenGerente = login("gerente@ejemplo.com");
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

	private ResultActions putAs(String path, String bearer) throws Exception {
		return mockMvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer));
	}

	private ResultActions deleteAs(String path, String bearer) throws Exception {
		return mockMvc.perform(delete(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer));
	}

	private String comment(String path, String text, String bearer) throws Exception {
		String json = postJson(path, Map.of("body", text), bearer).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("id").asString();
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void unAmigoComentaLaPublicacionYQuienNoEsAmigoNoPuede() throws Exception {
		comment("/api/v1/posts/" + publicacionDeAna + "/comments", "¡Bien ahí!", beto);

		getAs("/api/v1/posts/" + publicacionDeAna + "/comments", ana)
				.andExpect(jsonPath("$.items[0].authorAlias").value("beto_2"))
				.andExpect(jsonPath("$.items[0].body").value("¡Bien ahí!"))
				.andExpect(jsonPath("$.items[0].mine").value(false))
				.andExpect(jsonPath("$.items[0].canDelete").value(true));
		getAs("/api/v1/feed", ana).andExpect(jsonPath("$.items[0].comments").value(1));

		postJson("/api/v1/posts/" + publicacionDeAna + "/comments", Map.of("body", "Hola"), carla)
				.andExpect(status().isNotFound());
		getAs("/api/v1/posts/" + publicacionDeAna + "/comments", carla).andExpect(status().isNotFound());
	}

	@Test
	void lasNoticiasLasComentanMiembrosYPersonalPeroNoQuienNoEsMiembro() throws Exception {
		comment("/api/v1/news/" + noticia + "/comments", "¡Me apunto!", carla);
		comment("/api/v1/news/" + noticia + "/comments", "¡Los esperamos!", tokenGerente);

		getAs("/api/v1/news/" + noticia + "/comments", ana).andExpect(jsonPath("$.items.length()").value(2));
		getAs("/api/v1/news", ana).andExpect(jsonPath("$.items[0].comments").value(2));

		createUser("pendiente@ejemplo.com", "9700000005", "pendiente_1");
		postJson("/api/v1/news/" + noticia + "/comments", Map.of("body", "x"), login("pendiente@ejemplo.com"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("MEMBERSHIP_REQUIRED"));
	}

	@Test
	void unMiembroTiene20ComentariosAlDiaYElPersonal100() throws Exception {
		for (int i = 0; i < 20; i++) {
			jdbc.update("INSERT INTO comments (news_id, author_id, body) VALUES (?, ?, 'x')", noticia, anaId);
			jdbc.update("INSERT INTO comments (news_id, author_id, body) VALUES (?, ?, 'x')", noticia, gerente);
		}

		postJson("/api/v1/news/" + noticia + "/comments", Map.of("body", "El 21"), ana)
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("DAILY_LIMIT_REACHED"));
		postJson("/api/v1/news/" + noticia + "/comments", Map.of("body", "El 21 del gerente"), tokenGerente)
				.andExpect(status().isCreated());
	}

	@Test
	void borraElAutorDelComentarioOElDeLaPublicacionNadieMas() throws Exception {
		String deBeto = comment("/api/v1/posts/" + publicacionDeAna + "/comments", "Comentario de Beto", beto);
		String deAna = comment("/api/v1/posts/" + publicacionDeAna + "/comments", "Respuesta de Ana", ana);
		String enNoticia = comment("/api/v1/news/" + noticia + "/comments", "En la noticia", beto);

		deleteAs("/api/v1/comments/" + deAna, beto).andExpect(status().isNotFound());
		deleteAs("/api/v1/comments/" + enNoticia, ana).andExpect(status().isNotFound());
		// Ana borra el de Beto porque la publicacion es suya.
		deleteAs("/api/v1/comments/" + deBeto, ana).andExpect(status().isNoContent());
		deleteAs("/api/v1/comments/" + enNoticia, beto).andExpect(status().isNoContent());

		getAs("/api/v1/posts/" + publicacionDeAna + "/comments", beto)
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].body").value("Respuesta de Ana"));
		deleteAs("/api/v1/comments/" + deBeto, ana).andExpect(status().isNotFound());
	}

	@Test
	void conUnBloqueoNoSeVenLosComentariosDeEsaPersona() throws Exception {
		comment("/api/v1/news/" + noticia + "/comments", "Comentario de Carla", carla);

		putAs("/api/v1/me/blocks/carla_3", ana).andExpect(status().isNoContent());

		getAs("/api/v1/news/" + noticia + "/comments", ana).andExpect(jsonPath("$.items.length()").value(0));
		getAs("/api/v1/news/" + noticia + "/comments", beto).andExpect(jsonPath("$.items.length()").value(1));
	}

	@Test
	void unComentarioVacioODemasiadoLargoSeRechaza() throws Exception {
		postJson("/api/v1/news/" + noticia + "/comments", Map.of("body", "  "), ana).andExpect(status().isBadRequest());
		postJson("/api/v1/news/" + noticia + "/comments", Map.of("body", "x".repeat(501)), ana)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("TEXT_TOO_LONG"));
	}

	@Test
	void unMeGustaPorPersonaQueSePuedeQuitar() throws Exception {
		putAs("/api/v1/posts/" + publicacionDeAna + "/like", beto)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.likes").value(1))
				.andExpect(jsonPath("$.likedByMe").value(true));
		// Darlo otra vez no suma.
		putAs("/api/v1/posts/" + publicacionDeAna + "/like", beto).andExpect(jsonPath("$.likes").value(1));
		putAs("/api/v1/posts/" + publicacionDeAna + "/like", ana).andExpect(jsonPath("$.likes").value(2));

		getAs("/api/v1/feed", beto)
				.andExpect(jsonPath("$.items[0].likes").value(2))
				.andExpect(jsonPath("$.items[0].likedByMe").value(true));

		deleteAs("/api/v1/posts/" + publicacionDeAna + "/like", beto)
				.andExpect(jsonPath("$.likes").value(1))
				.andExpect(jsonPath("$.likedByMe").value(false));
		putAs("/api/v1/posts/" + publicacionDeAna + "/like", carla).andExpect(status().isNotFound());
	}

	@Test
	void lasNoticiasTambienRecibenMeGusta() throws Exception {
		putAs("/api/v1/news/" + noticia + "/like", carla).andExpect(jsonPath("$.likes").value(1));

		getAs("/api/v1/news", carla)
				.andExpect(jsonPath("$.items[0].likes").value(1))
				.andExpect(jsonPath("$.items[0].likedByMe").value(true));
		getAs("/api/v1/news", ana).andExpect(jsonPath("$.items[0].likedByMe").value(false));
	}

	@Test
	void noSeInteractuaConNoticiasRetiradas() throws Exception {
		jdbc.update("""
				UPDATE news_posts SET status = 'WITHDRAWN', withdrawn_at = now(), withdrawal_reason = 'Error'
				WHERE id = ?""", noticia);

		putAs("/api/v1/news/" + noticia + "/like", ana).andExpect(status().isNotFound());
		postJson("/api/v1/news/" + noticia + "/comments", Map.of("body", "x"), ana).andExpect(status().isNotFound());
	}

}
