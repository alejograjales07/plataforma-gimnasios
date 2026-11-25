package co.gymplatform.social.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.TestcontainersConfiguration;
import tools.jackson.databind.json.JsonMapper;

/** Avisos de comunidad (Tarea 10.7). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class CommunityNotificationTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de comunidad";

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
	private UUID carlaId;
	private UUID publicacionDeAna;
	private String ana;
	private String beto;
	private String carla;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sede = jdbc.queryForObject(
				"INSERT INTO branches (name, slug, status) VALUES ('Sede Comunidad', 'sede-comunidad', 'ACTIVE') RETURNING id",
				UUID.class);
		plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_COM', 'Mensual Comunidad', 'TIME_BASED', 'MONTHS', 1, 'ALL_BRANCHES', 90000) RETURNING id""",
				UUID.class);
		gerente = createUser("gerente@ejemplo.com", "9910000001", "gerente_1");
		anaId = createUser("ana@ejemplo.com", "9910000002", "ana_1");
		betoId = createUser("beto@ejemplo.com", "9910000003", "beto_2");
		carlaId = createUser("carla@ejemplo.com", "9910000004", "carla_3");
		makeActiveMember(anaId);
		makeActiveMember(betoId);
		makeActiveMember(carlaId);
		// Ana y Beto ya son amigos; Beto puede comentar las publicaciones de Ana.
		jdbc.update("""
				INSERT INTO friendships (requester_id, addressee_id, status, responded_at)
				VALUES (?, ?, 'ACCEPTED', now())""", anaId, betoId);
		publicacionDeAna = jdbc.queryForObject(
				"INSERT INTO posts (author_id, body) VALUES (?, 'Hoy corrí 5 km') RETURNING id", UUID.class, anaId);
		ana = login("ana@ejemplo.com");
		beto = login("beto@ejemplo.com");
		carla = login("carla@ejemplo.com");
	}

	// ---------------------------------------------------------------- ayudas

	private ResultActions post(String path, Object body, String bearer) throws Exception {
		var request = MockMvcRequestBuilders.post(path);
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
		post("/api/v1/auth/register", body, null).andExpect(status().isAccepted());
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
		String json = post("/api/v1/auth/login", Map.of("email", email, "password", PASSWORD), null)
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("accessToken").asString();
	}

	private List<Map<String, Object>> notices(UUID userId) {
		return jdbc.queryForList("""
				SELECT n.category, n.type, n.title, n.body,
				       (SELECT count(*) FROM notification_deliveries d WHERE d.notification_id = n.id) AS emails
				FROM notifications n WHERE n.user_id = ? ORDER BY n.created_at""", userId);
	}

	private void comment(String bearer, String text) throws Exception {
		post("/api/v1/posts/" + publicacionDeAna + "/comments", Map.of("body", text), bearer)
				.andExpect(status().is2xxSuccessful());
	}

	// ---------------------------------------------------------------- amistades

	@Test
	void laSolicitudDeAmistadYSuAceptacionSeAvisan() throws Exception {
		post("/api/v1/friend-requests", Map.of("alias", "ana_1"), carla).andExpect(status().isCreated());

		assertThat(notices(anaId)).singleElement().satisfies(n -> {
			assertThat(n.get("category")).isEqualTo("COMMUNITY");
			assertThat(n.get("type")).isEqualTo("FRIEND_REQUEST_RECEIVED");
			assertThat(n.get("title")).isEqualTo("Nueva solicitud de amistad");
			assertThat(n.get("body")).isEqualTo("carla_3 quiere ser tu amigo en la comunidad del gimnasio.");
			// Comunidad: correo apagado por defecto.
			assertThat(((Number) n.get("emails")).intValue()).isZero();
		});

		post("/api/v1/friend-requests/carla_3/accept", null, ana).andExpect(status().isOk());
		assertThat(notices(carlaId)).singleElement().satisfies(n -> {
			assertThat(n.get("type")).isEqualTo("FRIEND_REQUEST_ACCEPTED");
			assertThat(n.get("title")).isEqualTo("ana_1 aceptó tu solicitud de amistad");
		});
	}

	@Test
	void unaSolicitudRepetidaNoLlenaLaBandeja() throws Exception {
		post("/api/v1/friend-requests", Map.of("alias", "beto_2"), carla).andExpect(status().isCreated());
		post("/api/v1/friend-requests/carla_3/reject", null, beto).andExpect(status().is2xxSuccessful());
		post("/api/v1/friend-requests", Map.of("alias", "beto_2"), carla).andExpect(status().isCreated());

		assertThat(notices(betoId)).singleElement()
				.satisfies(n -> assertThat(n.get("type")).isEqualTo("FRIEND_REQUEST_RECEIVED"));
	}

	@Test
	void siAmbosSeEnvianSolicitudQuedanAmigosYSeAvisaAQuienLaEnvioPrimero() throws Exception {
		post("/api/v1/friend-requests", Map.of("alias", "beto_2"), carla).andExpect(status().isCreated());
		post("/api/v1/friend-requests", Map.of("alias", "carla_3"), beto).andExpect(status().is2xxSuccessful());

		assertThat(notices(carlaId)).singleElement()
				.satisfies(n -> assertThat(n.get("title")).isEqualTo("beto_2 aceptó tu solicitud de amistad"));
	}

	// ---------------------------------------------------------------- comentarios

	@Test
	void unComentarioAvisaAlAutorSinRepetirMientrasNoLoLea() throws Exception {
		comment(beto, "¡Qué bien!");
		assertThat(notices(anaId)).singleElement().satisfies(n -> {
			assertThat(n.get("type")).isEqualTo("POST_COMMENTED");
			assertThat(n.get("title")).isEqualTo("beto_2 comentó tu publicación");
			assertThat(n.get("body")).isEqualTo("“¡Qué bien!”");
		});

		// Mas comentarios mientras Ana no ha leido el aviso: no se crea otro.
		comment(beto, "Yo también quiero correr");
		assertThat(notices(anaId)).hasSize(1);

		// Ana lee sus avisos; el siguiente comentario si se avisa, recortado si es largo:
		// comillas + 79 caracteres + puntos suspensivos + comillas = 82.
		post("/api/v1/me/notifications/read-all", null, ana).andExpect(status().isOk());
		comment(beto, "x".repeat(150));
		assertThat(notices(anaId)).hasSize(2);
		assertThat((String) notices(anaId).get(1).get("body")).hasSize(82).endsWith("…”");

		// Los comentarios propios no se avisan.
		post("/api/v1/me/notifications/read-all", null, ana).andExpect(status().isOk());
		comment(ana, "Gracias");
		assertThat(notices(anaId)).hasSize(2);
	}

}
