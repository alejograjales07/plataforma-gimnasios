package co.gymplatform.notifications.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
import co.gymplatform.notifications.application.Notice;
import co.gymplatform.notifications.application.Notifier;
import co.gymplatform.notifications.domain.NotificationCategory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Bandeja de avisos y preferencias de correo (Tarea 10.2). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class NotificationInboxTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de bandeja";

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private Notifier notifier;

	private MockMvc mockMvc;

	private UUID sede;
	private UUID plan;
	private UUID ana;
	private String tokenTaquilla;
	private String tokenAna;
	private String tokenBeto;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sede = jdbc.queryForObject(
				"INSERT INTO branches (name, slug, status) VALUES ('Sede Bandeja', 'sede-bandeja', 'ACTIVE') RETURNING id",
				UUID.class);
		UUID taquilla = createUser("taquilla@ejemplo.com", "9970000001", "taquilla_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'RECEPTIONIST', ?)", taquilla,
				sede);
		plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_BANDEJA', 'Mensual Bandeja', 'TIME_BASED', 'MONTHS', 1, 'HOME_BRANCH', 90000) RETURNING id""",
				UUID.class);
		ana = createUser("ana@ejemplo.com", "9970000002", "ana_1");
		jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", ana, taquilla, sede);
		createUser("beto@ejemplo.com", "9970000003", "beto_2");

		tokenTaquilla = login("taquilla@ejemplo.com");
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

	private JsonNode json(ResultActions result) throws Exception {
		return jsonMapper.readTree(result.andReturn().getResponse().getContentAsString());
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

	private String login(String email) throws Exception {
		JsonNode json = json(send(post("/api/v1/auth/login"), Map.of("email", email, "password", PASSWORD), null)
				.andExpect(status().isOk()));
		return json.get("accessToken").asString();
	}

	/** Venta en recepcion: debe dejar el aviso "membresia registrada". */
	private String sellToAna() throws Exception {
		Map<String, Object> sale = Map.of("branchId", sede, "userId", ana, "planId", plan, "paymentMethod", "CASH");
		return json(send(post("/api/v1/staff/memberships"), sale, tokenTaquilla).andExpect(status().isCreated()))
				.get("id").asString();
	}

	private int emailDeliveries(UUID userId) {
		return jdbc.queryForObject("""
				SELECT count(*) FROM notification_deliveries d JOIN notifications n ON n.id = d.notification_id
				WHERE n.user_id = ? AND d.channel = 'EMAIL' AND d.status = 'PENDING'""", Integer.class, userId);
	}

	private Map<String, Object> preference(String category, boolean emailEnabled) {
		Map<String, Object> item = new LinkedHashMap<>();
		item.put("category", category);
		item.put("emailEnabled", emailEnabled);
		return item;
	}

	// ---------------------------------------------------------------- bandeja

	@Test
	void venderUnaMembresiaDejaUnAvisoSoloEnLaBandejaDelMiembro() throws Exception {
		String membershipId = sellToAna();

		send(get("/api/v1/me/notifications"), null, tokenAna)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].category").value("MEMBERSHIP"))
				.andExpect(jsonPath("$.items[0].type").value("MEMBERSHIP_REGISTERED"))
				.andExpect(jsonPath("$.items[0].title").value("Tu membresía quedó registrada"))
				.andExpect(jsonPath("$.items[0].read").value(false))
				.andExpect(jsonPath("$.items[0].data.membershipId").value(membershipId))
				.andExpect(jsonPath("$.nextCursor").doesNotExist());
		String body = json(send(get("/api/v1/me/notifications"), null, tokenAna)).get("items").get(0).get("body")
				.asString();
		assertThat(body).startsWith("Plan Mensual Bandeja: del ").doesNotContain("90000");
		send(get("/api/v1/me/notifications/unread-count"), null, tokenAna)
				.andExpect(jsonPath("$.unread").value(1));

		// El correo de membresias esta encendido por defecto: queda una entrega pendiente.
		assertThat(emailDeliveries(ana)).isEqualTo(1);

		// Nadie mas recibe el aviso.
		send(get("/api/v1/me/notifications"), null, tokenBeto).andExpect(jsonPath("$.items.length()").value(0));
		send(get("/api/v1/me/notifications"), null, tokenTaquilla).andExpect(jsonPath("$.items.length()").value(0));
		send(get("/api/v1/me/notifications"), null, null).andExpect(status().isUnauthorized());
	}

	@Test
	void sePuedeMarcarUnAvisoOTodosComoLeidos() throws Exception {
		String membershipId = sellToAna();
		send(post("/api/v1/staff/memberships/" + membershipId + "/cancel"), Map.of("reason", "Error de registro"),
				tokenTaquilla).andExpect(status().isOk());

		JsonNode items = json(send(get("/api/v1/me/notifications"), null, tokenAna)).get("items");
		assertThat(items).hasSize(2);
		// La mas reciente primero; el motivo interno de la anulacion no se muestra.
		assertThat(items.get(0).get("type").asString()).isEqualTo("MEMBERSHIP_CANCELLED");
		assertThat(items.get(0).get("body").asString()).doesNotContain("Error de registro");
		String cancelledId = items.get(0).get("id").asString();

		String firstRead = json(send(post("/api/v1/me/notifications/" + cancelledId + "/read"), null, tokenAna)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.read").value(true))).get("readAt").asString();
		send(post("/api/v1/me/notifications/" + cancelledId + "/read"), null, tokenAna)
				.andExpect(jsonPath("$.readAt").value(firstRead));
		send(get("/api/v1/me/notifications/unread-count"), null, tokenAna).andExpect(jsonPath("$.unread").value(1));
		send(get("/api/v1/me/notifications?unreadOnly=true"), null, tokenAna)
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].type").value("MEMBERSHIP_REGISTERED"));

		// Un aviso ajeno es igual a uno que no existe.
		send(post("/api/v1/me/notifications/" + cancelledId + "/read"), null, tokenBeto)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOTIFICATION_NOT_FOUND"));
		send(post("/api/v1/me/notifications/" + UUID.randomUUID() + "/read"), null, tokenAna)
				.andExpect(status().isNotFound());

		send(post("/api/v1/me/notifications/read-all"), null, tokenAna).andExpect(jsonPath("$.marked").value(1));
		send(post("/api/v1/me/notifications/read-all"), null, tokenAna).andExpect(jsonPath("$.marked").value(0));
		send(get("/api/v1/me/notifications/unread-count"), null, tokenAna).andExpect(jsonPath("$.unread").value(0));
	}

	@Test
	void laBandejaSeRecorreDeVeinteEnVeinteSinRepetir() throws Exception {
		for (int i = 1; i <= 25; i++) {
			notifier.notify(Notice.of(ana, NotificationCategory.COMMUNITY, "TEST", "Aviso " + i, "Cuerpo " + i,
					null));
		}
		JsonNode first = json(send(get("/api/v1/me/notifications"), null, tokenAna));
		assertThat(first.get("items")).hasSize(20);
		assertThat(first.get("items").get(0).get("title").asString()).isEqualTo("Aviso 25");
		String cursor = first.get("nextCursor").asString();

		JsonNode second = json(send(get("/api/v1/me/notifications?cursor=" + cursor), null, tokenAna));
		assertThat(second.get("items")).hasSize(5);
		assertThat(second.path("nextCursor").isString()).isFalse();

		Set<String> ids = new HashSet<>();
		first.get("items").forEach(n -> ids.add(n.get("id").asString()));
		second.get("items").forEach(n -> ids.add(n.get("id").asString()));
		assertThat(ids).hasSize(25);

		send(get("/api/v1/me/notifications?cursor=no-es-un-cursor"), null, tokenAna)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_CURSOR"));
	}

	@Test
	void unaClaveUnicaEvitaAvisosRepetidos() {
		Notice recordatorio = Notice.of(ana, NotificationCategory.MEMBERSHIP, "TEST", "Recordatorio", "Una vez",
				Map.of()).withDedupKey("PRUEBA:" + ana);

		assertThat(notifier.notify(recordatorio)).isTrue();
		assertThat(notifier.notify(recordatorio)).isFalse();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ?", Integer.class, ana))
				.isEqualTo(1);
		assertThat(emailDeliveries(ana)).isEqualTo(1);
	}

	// ---------------------------------------------------------------- preferencias

	@Test
	void elCorreoSeEnciendeOApagaPorGrupoYQuedaRegistrado() throws Exception {
		send(get("/api/v1/me/notification-preferences"), null, tokenAna)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(5))
				.andExpect(jsonPath("$[0].category").value("MEMBERSHIP"))
				.andExpect(jsonPath("$[0].emailEnabled").value(true))
				.andExpect(jsonPath("$[0].usingDefault").value(true))
				.andExpect(jsonPath("$[4].category").value("COMMUNITY"))
				.andExpect(jsonPath("$[4].emailEnabled").value(false));

		List<Map<String, Object>> changes = List.of(preference("MEMBERSHIP", false), preference("COMMUNITY", true));
		send(put("/api/v1/me/notification-preferences"), Map.of("preferences", changes), tokenAna)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].emailEnabled").value(false))
				.andExpect(jsonPath("$[0].usingDefault").value(false))
				.andExpect(jsonPath("$[0].updatedAt").exists())
				.andExpect(jsonPath("$[4].emailEnabled").value(true))
				.andExpect(jsonPath("$[1].usingDefault").value(true));
		// Repetir los mismos valores no genera un registro nuevo.
		send(put("/api/v1/me/notification-preferences"), Map.of("preferences", changes), tokenAna)
				.andExpect(status().isOk());
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM audit_logs WHERE action = 'NOTIFICATION_PREFERENCES_UPDATED' AND actor_user_id = ?",
				Integer.class, ana)).isEqualTo(1);

		// Con el correo de membresias apagado, la venta solo deja el aviso en la bandeja.
		sellToAna();
		assertThat(emailDeliveries(ana)).isZero();
		send(get("/api/v1/me/notifications/unread-count"), null, tokenAna).andExpect(jsonPath("$.unread").value(1));
		// Comunidad ahora si va por correo.
		notifier.notify(Notice.of(ana, NotificationCategory.COMMUNITY, "TEST", "Solicitud", "Alguien te escribió",
				null));
		assertThat(emailDeliveries(ana)).isEqualTo(1);

		// Las preferencias de una persona no cambian las de otra.
		send(get("/api/v1/me/notification-preferences"), null, tokenBeto)
				.andExpect(jsonPath("$[0].emailEnabled").value(true))
				.andExpect(jsonPath("$[0].usingDefault").value(true));
	}

	@Test
	void lasPreferenciasSeValidan() throws Exception {
		send(put("/api/v1/me/notification-preferences"), Map.of("preferences", List.of()), tokenAna)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		send(put("/api/v1/me/notification-preferences"),
				Map.of("preferences", List.of(preference("PUBLICIDAD", true))), tokenAna)
				.andExpect(status().isBadRequest());
		send(put("/api/v1/me/notification-preferences"),
				Map.of("preferences", List.of(preference("COMMUNITY", true), preference("COMMUNITY", false))),
				tokenAna)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("PREFERENCE_DUPLICATED"));
		send(get("/api/v1/me/notification-preferences"), null, null).andExpect(status().isUnauthorized());
	}

}
