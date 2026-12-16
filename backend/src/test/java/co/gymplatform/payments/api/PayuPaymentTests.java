package co.gymplatform.payments.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.TestcontainersConfiguration;
import co.gymplatform.payments.application.PaymentStatusService;
import co.gymplatform.payments.application.gateway.GatewayNotification;
import co.gymplatform.payments.application.gateway.GatewayUnavailableException;
import co.gymplatform.payments.application.gateway.PayuApi;
import tools.jackson.databind.json.JsonMapper;

/**
 * PayU (Tarea 11.6) sin internet: la API de consultas de PayU se reemplaza
 * por un doble de prueba. Las ordenes PAYU se crean directo en la base porque
 * la pasarela activa de las pruebas es la simulada.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class PayuPaymentTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas con la pasarela real";

	private static final String TOKEN = "token-de-prueba-del-enlace";

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private PaymentStatusService statusService;

	@MockitoBean
	private PayuApi payuApi;

	private MockMvc mockMvc;

	private UUID sede;
	private UUID plan;
	private UUID ana;
	private UUID beto;
	private UUID carla;
	private String tokenAna;
	private String tokenBeto;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sede = jdbc.queryForObject(
				"INSERT INTO branches (name, slug, status) VALUES ('Sede PayU', 'sede-payu', 'ACTIVE') RETURNING id",
				UUID.class);
		plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access,
				                              price_cop, sold_online)
				VALUES ('MENSUAL_PAYU', 'Mensual PayU', 'TIME_BASED', 'MONTHS', 1, 'ALL_BRANCHES', 90000, true)
				RETURNING id""", UUID.class);
		UUID taquilla = createUser("taquilla@ejemplo.com", "9860000001", "taquilla_1");
		ana = createUser("ana@ejemplo.com", "9860000002", "ana_1");
		beto = createUser("beto@ejemplo.com", "9860000003", "beto_2");
		carla = createUser("carla@ejemplo.com", "9860000004", "carla_3");
		for (UUID member : new UUID[] { ana, beto, carla }) {
			jdbc.update("""
					INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
					VALUES (?, 'VERIFIED', ?, now(), ?)""", member, taquilla, sede);
		}
		tokenAna = login("ana@ejemplo.com");
		tokenBeto = login("beto@ejemplo.com");
	}

	// ---------------------------------------------------------------- ayudas

	private ResultActions send(MockHttpServletRequestBuilder request, String bearer) throws Exception {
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

	private static String sha256(String text) throws Exception {
		return HexFormat.of().formatHex(
				MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
	}

	private static String md5(String text) throws Exception {
		return HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(text.getBytes(StandardCharsets.UTF_8)));
	}

	/** Orden PAYU pendiente; vencida = su enlace ya expiro. */
	private UUID payuOrder(UUID userId, boolean vencida) throws Exception {
		String created = vencida ? "now() - interval '2 hours'" : "now()";
		String expires = vencida ? "now() - interval '1 hour'" : "now() + interval '60 minutes'";
		return jdbc.queryForObject("""
				INSERT INTO payment_orders (user_id, plan_id, branch_id, plan_name_snapshot, amount_cop, gateway,
				                            checkout_token_hash, created_at, expires_at)
				VALUES (?, ?, ?, 'Mensual PayU', 90000, 'PAYU', ?, %s, %s) RETURNING id""".formatted(created, expires),
				UUID.class, userId, plan, sede, sha256(TOKEN));
	}

	private void payuSays(UUID orderId, String status, long amount) {
		when(payuApi.findByReference(orderId))
				.thenReturn(Optional.of(new GatewayNotification(orderId, "PAYU-TX-" + status, status, amount, "COP")));
	}

	private String orderStatus(UUID orderId) {
		return jdbc.queryForObject("SELECT status FROM payment_orders WHERE id = ?", String.class, orderId);
	}

	private int memberships(UUID userId) {
		return jdbc.queryForObject("SELECT count(*) FROM memberships WHERE user_id = ?", Integer.class, userId);
	}

	// ---------------------------------------------------------------- pagina de pago

	@Test
	void laPaginaDePagoLlevaAlSandboxConLosDatosMinimosDelComprador() throws Exception {
		UUID order = payuOrder(ana, false);

		mockMvc.perform(get("/pay/" + order).param("t", TOKEN))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("sandbox.checkout.payulatam.com")))
				.andExpect(content().string(containsString("Ir a pagar con PayU")))
				.andExpect(content().string(containsString("name=\"buyerEmail\" value=\"ana@ejemplo.com\"")))
				.andExpect(content().string(containsString("name=\"buyerFullName\" value=\"Persona Prueba\"")))
				.andExpect(content().string(containsString("/pay/" + order + "/return")))
				.andExpect(content().string(not(containsString("9860000002"))))
				.andExpect(content().string(not(containsString("clave-de-prueba"))));
	}

	// ---------------------------------------------------------------- regreso desde PayU

	@Test
	void alVolverDePayuSeLePreguntaYSeActivaLaMembresia() throws Exception {
		UUID order = payuOrder(ana, false);
		payuSays(order, "APPROVED", 90000);

		mockMvc.perform(get("/pay/" + order + "/return"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Tu membresía ya está activa")));

		assertThat(orderStatus(order)).isEqualTo("APPROVED");
		assertThat(jdbc.queryForObject("SELECT origin FROM memberships WHERE user_id = ?", String.class, ana))
				.isEqualTo("ONLINE_PAYMENT");
		assertThat(jdbc.queryForObject("SELECT reference FROM payments WHERE user_id = ?", String.class, ana))
				.isEqualTo("PAYU-TX-APPROVED");

		// Volver otra vez no crea otra membresia.
		mockMvc.perform(get("/pay/" + order + "/return")).andExpect(status().isOk());
		assertThat(memberships(ana)).isEqualTo(1);
	}

	@Test
	void siPayuNoRespondeLaPaginaDiceQueElPagoSigueEnProceso() throws Exception {
		UUID order = payuOrder(ana, false);
		when(payuApi.findByReference(order)).thenThrow(new GatewayUnavailableException("PAYU_UNREACHABLE"));

		mockMvc.perform(get("/pay/" + order + "/return"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Tu pago está en proceso")));
		assertThat(orderStatus(order)).isEqualTo("PENDING");
	}

	// ---------------------------------------------------------------- consultar desde la app

	@Test
	void elMiembroConsultaElEstadoDeSuPago() throws Exception {
		UUID order = payuOrder(ana, false);
		payuSays(order, "DECLINED", 90000);

		send(post("/api/v1/me/payment-orders/" + order + "/refresh"), tokenBeto).andExpect(status().isNotFound());
		send(post("/api/v1/me/payment-orders/" + order + "/refresh"), tokenAna)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("DECLINED"));
		assertThat(memberships(ana)).isZero();
	}

	@Test
	void siPayuNoRespondeLaConsultaDevuelve503() throws Exception {
		UUID order = payuOrder(ana, false);
		when(payuApi.findByReference(order)).thenThrow(new GatewayUnavailableException("PAYU_UNREACHABLE"));

		send(post("/api/v1/me/payment-orders/" + order + "/refresh"), tokenAna)
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("PAYMENT_STATUS_UNAVAILABLE"));
	}

	// ---------------------------------------------------------------- vencimiento

	@Test
	void antesDeVencerUnaOrdenDePayuSeLePregunta() throws Exception {
		UUID sinPago = payuOrder(ana, true);
		UUID pagada = payuOrder(beto, true);
		UUID sinRespuesta = payuOrder(carla, true);
		when(payuApi.findByReference(sinPago)).thenReturn(Optional.empty());
		payuSays(pagada, "APPROVED", 90000);
		when(payuApi.findByReference(sinRespuesta)).thenThrow(new GatewayUnavailableException("PAYU_UNREACHABLE"));

		assertThat(statusService.expireDueExternal()).isEqualTo(1);

		assertThat(orderStatus(sinPago)).isEqualTo("EXPIRED");
		assertThat(orderStatus(pagada)).isEqualTo("APPROVED");
		assertThat(memberships(beto)).isEqualTo(1);
		// Nunca se vence un pago que quiza se cobro: se vuelve a preguntar despues.
		assertThat(orderStatus(sinRespuesta)).isEqualTo("PENDING");
	}

	// ---------------------------------------------------------------- pagina de confirmacion de PayU

	private ResultActions confirmation(UUID order, String value, String signedValue) throws Exception {
		String sign = md5("clave-de-prueba~508029~" + order + "~" + signedValue + "~COP~4");
		return mockMvc.perform(post("/api/v1/payments/webhooks/payu")
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.param("merchant_id", "508029").param("reference_sale", order.toString()).param("value", value)
				.param("currency", "COP").param("state_pol", "4").param("transaction_id", "PAYU-CONF-1")
				.param("sign", sign));
	}

	@Test
	void laConfirmacionDePayuBienFirmadaActivaLaMembresia() throws Exception {
		UUID order = payuOrder(ana, false);

		confirmation(order, "90000.00", "90000.0").andExpect(status().isOk());

		assertThat(orderStatus(order)).isEqualTo("APPROVED");
		assertThat(memberships(ana)).isEqualTo(1);
	}

	@Test
	void unaConfirmacionDePayuAlteradaSeRechaza() throws Exception {
		UUID order = payuOrder(ana, false);

		// Firmada para 1000 pero dice 90000: la firma no coincide.
		confirmation(order, "90000.00", "1000.0").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_NOTIFICATION"));

		assertThat(orderStatus(order)).isEqualTo("PENDING");
		assertThat(memberships(ana)).isZero();
	}

}
