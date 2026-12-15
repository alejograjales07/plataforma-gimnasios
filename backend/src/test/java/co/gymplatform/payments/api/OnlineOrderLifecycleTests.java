package co.gymplatform.payments.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.time.LocalDate;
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
import co.gymplatform.payments.application.PaymentOrderService;
import co.gymplatform.payments.application.gateway.SimulatedGateway;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Ciclo de una compra en linea: cancelar, vencer, avisos y revision del personal (Tarea 11.5). */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class OnlineOrderLifecycleTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas del ciclo de pagos";

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private SimulatedGateway simulatedGateway;

	@Autowired
	private PaymentOrderService orderService;

	private MockMvc mockMvc;

	private UUID sede;
	private UUID otraSede;
	private UUID plan;
	private UUID ana;
	private String tokenGerente;
	private String tokenTaquilla;
	private String tokenOtraCaja;
	private String tokenAna;
	private String tokenBeto;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sede = jdbc.queryForObject(
				"INSERT INTO branches (name, slug, status) VALUES ('Sede Ciclo Pagos', 'sede-ciclo-pagos', 'ACTIVE') RETURNING id",
				UUID.class);
		otraSede = jdbc.queryForObject(
				"INSERT INTO branches (name, slug, status) VALUES ('Sede Otra Caja', 'sede-otra-caja', 'ACTIVE') RETURNING id",
				UUID.class);
		plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_CICLO', 'Mensual Ciclo', 'TIME_BASED', 'MONTHS', 1, 'ALL_BRANCHES', 90000) RETURNING id""",
				UUID.class);
		UUID gerente = createUser("gerente@ejemplo.com", "9870000001", "gerente_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code) VALUES (?, 'GYM_ADMIN')", gerente);
		UUID taquilla = createUser("taquilla@ejemplo.com", "9870000002", "taquilla_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'RECEPTIONIST', ?)", taquilla,
				sede);
		UUID otraCaja = createUser("otra.caja@ejemplo.com", "9870000003", "otra_caja");
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'RECEPTIONIST', ?)", otraCaja,
				otraSede);
		ana = createUser("ana@ejemplo.com", "9870000004", "ana_1");
		UUID beto = createUser("beto@ejemplo.com", "9870000005", "beto_2");
		for (UUID member : new UUID[] { ana, beto }) {
			jdbc.update("""
					INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
					VALUES (?, 'VERIFIED', ?, now(), ?)""", member, taquilla, sede);
		}
		tokenGerente = login("gerente@ejemplo.com");
		tokenTaquilla = login("taquilla@ejemplo.com");
		tokenOtraCaja = login("otra.caja@ejemplo.com");
		tokenAna = login("ana@ejemplo.com");
		tokenBeto = login("beto@ejemplo.com");
		send(put("/api/v1/admin/plans/" + plan + "/online-sale"), Map.of("enabled", true), tokenGerente)
				.andExpect(status().isOk());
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

	/** Crea una orden y devuelve [id, token del enlace]. */
	private String[] newOrder(String bearer) throws Exception {
		JsonNode created = json(send(post("/api/v1/me/payment-orders"), Map.of("planId", plan, "branchId", sede),
				bearer).andExpect(status().isCreated()));
		String token = URI.create(created.get("checkoutUrl").asString()).getQuery().substring("t=".length());
		return new String[] { created.get("order").get("id").asString(), token };
	}

	private void confirm(String orderId, String result, long amount) throws Exception {
		String body = simulatedGateway.notificationBody(UUID.fromString(orderId), result, amount, "COP");
		mockMvc.perform(post("/api/v1/payments/webhooks/simulated").contentType(MediaType.APPLICATION_JSON)
				.content(body).header(SimulatedGateway.SIGNATURE_HEADER, simulatedGateway.sign(body)))
				.andExpect(status().isOk());
	}

	private String orderStatus(String orderId) {
		return jdbc.queryForObject("SELECT status FROM payment_orders WHERE id = ?::uuid", String.class, orderId);
	}

	// ---------------------------------------------------------------- cancelar

	@Test
	void elMiembroCancelaSuPagoPendienteYPuedeIniciarOtro() throws Exception {
		String[] o = newOrder(tokenAna);

		send(post("/api/v1/me/payment-orders/" + o[0] + "/cancel"), null, tokenBeto)
				.andExpect(status().isNotFound());
		send(post("/api/v1/me/payment-orders/" + o[0] + "/cancel"), null, tokenAna)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CANCELLED"));
		send(post("/api/v1/me/payment-orders/" + o[0] + "/cancel"), null, tokenAna)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ORDER_NOT_PENDING"));

		newOrder(tokenAna);
	}

	@Test
	void unPagoAprobadoDespuesDeCancelarSeRespeta() throws Exception {
		String[] o = newOrder(tokenAna);
		send(post("/api/v1/me/payment-orders/" + o[0] + "/cancel"), null, tokenAna).andExpect(status().isOk());

		confirm(o[0], "APPROVED", 90000);

		assertThat(orderStatus(o[0])).isEqualTo("APPROVED");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM memberships WHERE user_id = ?", Integer.class, ana))
				.isEqualTo(1);
	}

	// ---------------------------------------------------------------- vencer

	@Test
	void lasOrdenesAbandonadasSeVencenSinTocarLasVigentes() throws Exception {
		String[] vieja = newOrder(tokenAna);
		jdbc.update("""
				UPDATE payment_orders SET created_at = now() - interval '2 hours', expires_at = now() - interval '1 hour'
				WHERE id = ?::uuid""", vieja[0]);
		String[] nueva = newOrder(tokenBeto);

		assertThat(orderService.expireDue()).isEqualTo(1);

		assertThat(orderStatus(vieja[0])).isEqualTo("EXPIRED");
		assertThat(orderStatus(nueva[0])).isEqualTo("PENDING");
	}

	// ---------------------------------------------------------------- avisos

	@Test
	void unPagoRechazadoLlegaComoAvisoSinMontos() throws Exception {
		String[] o = newOrder(tokenAna);

		confirm(o[0], "DECLINED", 90000);

		JsonNode inbox = json(send(get("/api/v1/me/notifications"), null, tokenAna).andExpect(status().isOk()));
		JsonNode first = inbox.get("items").get(0);
		assertThat(first.get("type").asString()).isEqualTo("PAYMENT_DECLINED");
		assertThat(first.get("category").asString()).isEqualTo("MEMBERSHIP");
		String text = first.get("title").asString() + " " + first.get("body").asString();
		assertThat(text).contains("Mensual Ciclo").doesNotContain("90000").doesNotContain("90.000");
	}

	@Test
	void unMontoDistintoAvisaQueElPagoEstaEnRevision() throws Exception {
		String[] o = newOrder(tokenAna);

		confirm(o[0], "APPROVED", 1000);

		assertThat(orderStatus(o[0])).isEqualTo("ERROR");
		send(get("/api/v1/me/notifications"), null, tokenAna)
				.andExpect(jsonPath("$.items[0].type").value("PAYMENT_REVIEW"));
	}

	// ---------------------------------------------------------------- revision del personal

	@Test
	void recepcionVeLasComprasEnLineaDeSuSede() throws Exception {
		String[] rechazada = newOrder(tokenAna);
		confirm(rechazada[0], "DECLINED", 90000);
		newOrder(tokenBeto);

		send(get("/api/v1/staff/payments/online-orders?branchId=" + sede), null, tokenTaquilla)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(2))
				.andExpect(jsonPath("$[0].memberAlias").value("beto_2"))
				.andExpect(jsonPath("$[0].status").value("PENDING"));
		send(get("/api/v1/staff/payments/online-orders?branchId=" + sede + "&status=declined"), null, tokenTaquilla)
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].memberAlias").value("ana_1"))
				.andExpect(jsonPath("$[0].planName").value("Mensual Ciclo"));
		send(get("/api/v1/staff/payments/online-orders?branchId=" + sede + "&status=PAGADO"), null, tokenTaquilla)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_STATUS"));
	}

	@Test
	void niOtraSedeNiUnMiembroVenLasComprasDeLaSede() throws Exception {
		newOrder(tokenAna);

		send(get("/api/v1/staff/payments/online-orders?branchId=" + sede), null, tokenOtraCaja)
				.andExpect(status().isForbidden());
		send(get("/api/v1/staff/payments/online-orders?branchId=" + sede), null, tokenAna)
				.andExpect(status().isForbidden());
		send(get("/api/v1/staff/payments/online-orders?branchId=" + otraSede), null, tokenOtraCaja)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(0));
	}

}
