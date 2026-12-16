package co.gymplatform.payments.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.TestcontainersConfiguration;
import co.gymplatform.payments.application.gateway.SimulatedGateway;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Compra en linea con la pasarela simulada (Tarea 11.4). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class OnlinePurchaseTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de compra en linea";

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Bogota"));

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private SimulatedGateway simulatedGateway;

	private MockMvc mockMvc;

	private UUID sede;
	private UUID plan;
	private UUID ana;
	private String tokenGerente;
	private String tokenTaquilla;
	private String tokenAna;
	private String tokenBeto;
	private String tokenCarla;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sede = jdbc.queryForObject(
				"INSERT INTO branches (name, slug, status) VALUES ('Sede En Linea', 'sede-en-linea', 'ACTIVE') RETURNING id",
				UUID.class);
		plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_WEB', 'Mensual Web', 'TIME_BASED', 'MONTHS', 1, 'HOME_BRANCH', 90000) RETURNING id""",
				UUID.class);
		UUID gerente = createUser("gerente@ejemplo.com", "9880000001", "gerente_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code) VALUES (?, 'GYM_ADMIN')", gerente);
		UUID taquilla = createUser("taquilla@ejemplo.com", "9880000002", "taquilla_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'RECEPTIONIST', ?)", taquilla,
				sede);
		ana = createUser("ana@ejemplo.com", "9880000003", "ana_1");
		UUID beto = createUser("beto@ejemplo.com", "9880000004", "beto_2");
		createUser("carla@ejemplo.com", "9880000005", "carla_3"); // sin vincular
		for (UUID member : new UUID[] { ana, beto }) {
			jdbc.update("""
					INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
					VALUES (?, 'VERIFIED', ?, now(), ?)""", member, taquilla, sede);
		}
		tokenGerente = login("gerente@ejemplo.com");
		tokenTaquilla = login("taquilla@ejemplo.com");
		tokenAna = login("ana@ejemplo.com");
		tokenBeto = login("beto@ejemplo.com");
		tokenCarla = login("carla@ejemplo.com");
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
		return json(send(post("/api/v1/auth/login"), Map.of("email", email, "password", PASSWORD), null)
				.andExpect(status().isOk())).get("accessToken").asString();
	}

	private void sellOnline() throws Exception {
		send(put("/api/v1/admin/plans/" + plan + "/online-sale"), Map.of("enabled", true), tokenGerente)
				.andExpect(status().isOk());
	}

	private ResultActions order(String bearer) throws Exception {
		return send(post("/api/v1/me/payment-orders"), Map.of("planId", plan, "branchId", sede), bearer);
	}

	/** Crea la orden de Ana y devuelve [id, token del enlace]. */
	private String[] anaOrders() throws Exception {
		sellOnline();
		JsonNode created = json(order(tokenAna).andExpect(status().isCreated()));
		URI link = URI.create(created.get("checkoutUrl").asString());
		String token = link.getQuery().substring("t=".length());
		return new String[] { created.get("order").get("id").asString(), token };
	}

	private ResultActions press(String orderId, String token, String result) throws Exception {
		return mockMvc.perform(post("/pay/" + orderId + "/simulated").param("t", token).param("result", result));
	}

	private ResultActions webhook(String body, String signature) throws Exception {
		var request = post("/api/v1/payments/webhooks/simulated").contentType(MediaType.APPLICATION_JSON).content(body);
		if (signature != null) {
			request.header(SimulatedGateway.SIGNATURE_HEADER, signature);
		}
		return mockMvc.perform(request);
	}

	private String orderStatus(String orderId) {
		return jdbc.queryForObject("SELECT status FROM payment_orders WHERE id = ?::uuid", String.class, orderId);
	}

	private int memberships() {
		return jdbc.queryForObject("SELECT count(*) FROM memberships WHERE user_id = ?", Integer.class, ana);
	}

	// ---------------------------------------------------------------- planes

	@Test
	void soloElAdministradorDecideQuePlanesSeVendenEnLinea() throws Exception {
		send(get("/api/v1/plans"), null, null).andExpect(jsonPath("$[?(@.code == 'MENSUAL_WEB')].soldOnline")
				.value(false));
		send(put("/api/v1/admin/plans/" + plan + "/online-sale"), Map.of("enabled", true), tokenTaquilla)
				.andExpect(status().isForbidden());

		sellOnline();

		send(get("/api/v1/plans"), null, null).andExpect(jsonPath("$[?(@.code == 'MENSUAL_WEB')].soldOnline")
				.value(true));
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM audit_logs WHERE action = 'PLAN_ONLINE_SALE_CHANGED' AND entity_id = ?",
				Integer.class, plan)).isEqualTo(1);
	}

	// ---------------------------------------------------------------- ordenes

	@Test
	void unaOrdenFijaElPrecioEnElServidorYSoloHayUnaPendiente() throws Exception {
		order(tokenAna).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PLAN_NOT_SOLD_ONLINE"));
		sellOnline();
		order(tokenCarla).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("MEMBER_NOT_LINKED"));

		JsonNode created = json(order(tokenAna).andExpect(status().isCreated()));
		assertThat(created.get("order").get("status").asString()).isEqualTo("PENDING");
		assertThat(created.get("order").get("amountCop").asLong()).isEqualTo(90000);
		assertThat(created.get("order").get("branchName").asString()).isEqualTo("Sede En Linea");
		assertThat(created.get("checkoutUrl").asString()).contains("/pay/" + created.get("order").get("id").asString()
				+ "?t=");
		// El enlace nunca se guarda: solo su huella.
		String token = URI.create(created.get("checkoutUrl").asString()).getQuery().substring(2);
		assertThat(jdbc.queryForObject("SELECT checkout_token_hash FROM payment_orders", String.class))
				.hasSize(64).isNotEqualTo(token);

		order(tokenAna).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ORDER_PENDING"));
		String id = created.get("order").get("id").asString();
		send(get("/api/v1/me/payment-orders/" + id), null, tokenAna).andExpect(status().isOk());
		send(get("/api/v1/me/payment-orders/" + id), null, tokenBeto).andExpect(status().isNotFound());
		send(get("/api/v1/me/payment-orders"), null, tokenAna).andExpect(jsonPath("$.length()").value(1));
	}

	// ---------------------------------------------------------------- pagina de pago

	@Test
	void laPaginaDePagoExigeElTokenDelEnlace() throws Exception {
		String[] o = anaOrders();

		mockMvc.perform(get("/pay/" + o[0]).param("t", o[1]))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("Mensual Web")))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("Aprobar pago")));
		mockMvc.perform(get("/pay/" + o[0]).param("t", "token-inventado"))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("Pago no encontrado")));
		press(o[0], "token-inventado", "APPROVED");
		assertThat(orderStatus(o[0])).isEqualTo("PENDING");
	}

	@Test
	void aprobarActivaLaMembresiaUnaSolaVezYEntraALaCaja() throws Exception {
		String[] o = anaOrders();

		press(o[0], o[1], "APPROVED").andExpect(content().string(
				org.hamcrest.Matchers.containsString("Tu membresía ya está activa")));

		assertThat(orderStatus(o[0])).isEqualTo("APPROVED");
		Map<String, Object> membership = jdbc.queryForMap("SELECT * FROM memberships WHERE user_id = ?", ana);
		assertThat(membership).containsEntry("origin", "ONLINE_PAYMENT").containsEntry("sold_at_branch_id", sede)
				.containsEntry("home_branch_id", sede).containsEntry("registered_by", null);
		assertThat(membership.get("start_date").toString()).isEqualTo(TODAY.toString());
		send(get("/api/v1/me/membership"), null, tokenAna).andExpect(jsonPath("$.status").value("ACTIVE"));
		send(get("/api/v1/me/notifications"), null, tokenAna)
				.andExpect(jsonPath("$.items[0].type").value("MEMBERSHIP_REGISTERED"));
		send(get("/api/v1/staff/payments/daily?branchId=" + sede), null, tokenTaquilla)
				.andExpect(jsonPath("$.totalsByMethod.ONLINE").value(90000))
				.andExpect(jsonPath("$.items[0].receivedByAlias").doesNotExist());

		// Una confirmacion repetida no crea otra membresia.
		String body = simulatedGateway.notificationBody(UUID.fromString(o[0]), "APPROVED", 90000, "COP");
		webhook(body, simulatedGateway.sign(body)).andExpect(status().isOk());
		assertThat(memberships()).isEqualTo(1);
		assertThat(jdbc.queryForObject(
				"SELECT outcome FROM payment_notifications ORDER BY received_at DESC LIMIT 1", String.class))
				.isEqualTo("DUPLICATE");
	}

	@Test
	void rechazarNoCreaMembresia() throws Exception {
		String[] o = anaOrders();

		press(o[0], o[1], "DECLINED").andExpect(content().string(
				org.hamcrest.Matchers.containsString("No se hizo ningún cobro")));

		assertThat(orderStatus(o[0])).isEqualTo("DECLINED");
		assertThat(memberships()).isZero();
		// Despues de un rechazo se puede intentar otra vez.
		order(tokenAna).andExpect(status().isCreated());
	}

	// ---------------------------------------------------------------- confirmaciones

	@Test
	void unaConfirmacionFalsaOConOtroMontoNoActivaNada() throws Exception {
		String[] o = anaOrders();
		UUID orderId = UUID.fromString(o[0]);

		String good = simulatedGateway.notificationBody(orderId, "APPROVED", 90000, "COP");
		webhook(good, "firma-inventada").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_NOTIFICATION"));
		webhook(good, null).andExpect(status().isBadRequest());
		assertThat(orderStatus(o[0])).isEqualTo("PENDING");
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM payment_notifications WHERE signature_valid = false", Integer.class)).isEqualTo(2);

		String cheaper = simulatedGateway.notificationBody(orderId, "APPROVED", 1000, "COP");
		webhook(cheaper, simulatedGateway.sign(cheaper)).andExpect(status().isOk());
		assertThat(orderStatus(o[0])).isEqualTo("ERROR");
		assertThat(memberships()).isZero();
	}

	@Test
	void unPagoAprobadoSeRespetaAunqueLaOrdenHayaVencido() throws Exception {
		String[] o = anaOrders();
		jdbc.update("""
				UPDATE payment_orders SET status = 'EXPIRED', expires_at = created_at + interval '1 minute'
				WHERE id = ?::uuid""", o[0]);

		String body = simulatedGateway.notificationBody(UUID.fromString(o[0]), "APPROVED", 90000, "COP");
		webhook(body, simulatedGateway.sign(body)).andExpect(status().isOk());

		assertThat(orderStatus(o[0])).isEqualTo("APPROVED");
		assertThat(memberships()).isEqualTo(1);
	}

}
