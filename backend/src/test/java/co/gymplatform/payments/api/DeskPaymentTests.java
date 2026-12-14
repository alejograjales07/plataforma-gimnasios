package co.gymplatform.payments.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.TestcontainersConfiguration;
import tools.jackson.databind.json.JsonMapper;

/** Pagos en el gimnasio y caja del dia (Tarea 11.3). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class DeskPaymentTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de caja diaria";

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Bogota"));

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	private MockMvc mockMvc;

	private UUID sedeSur;
	private UUID plan;
	private UUID taquilla;
	private UUID ana;
	private UUID beto;
	private String tokenTaquilla;
	private String tokenCajaNorte;
	private String tokenAna;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sedeSur = insertBranch("Sede Sur Caja", "sur-caja");
		UUID sedeNorte = insertBranch("Sede Norte Caja", "norte-caja");
		plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_CAJA', 'Mensual Caja', 'TIME_BASED', 'MONTHS', 1, 'ALL_BRANCHES', 90000) RETURNING id""",
				UUID.class);
		taquilla = createUser("taquilla@ejemplo.com", "9890000001", "taquilla_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'RECEPTIONIST', ?)", taquilla,
				sedeSur);
		UUID cajaNorte = createUser("cajero.norte@ejemplo.com", "9890000002", "cajero_norte");
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'RECEPTIONIST', ?)", cajaNorte,
				sedeNorte);
		ana = createUser("ana@ejemplo.com", "9890000003", "ana_1");
		beto = createUser("beto@ejemplo.com", "9890000004", "beto_2");
		verify(ana);
		verify(beto);
		tokenTaquilla = login("taquilla@ejemplo.com");
		tokenCajaNorte = login("cajero.norte@ejemplo.com");
		tokenAna = login("ana@ejemplo.com");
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

	private void verify(UUID userId) {
		jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", userId, taquilla, sedeSur);
	}

	private String login(String email) throws Exception {
		String json = send(post("/api/v1/auth/login"), Map.of("email", email, "password", PASSWORD), null)
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("accessToken").asString();
	}

	private UUID insertBranch(String name, String slug) {
		return jdbc.queryForObject("INSERT INTO branches (name, slug, status) VALUES (?, ?, 'ACTIVE') RETURNING id",
				UUID.class, name, slug);
	}

	private Map<String, Object> sale(UUID userId, String method, String reference) {
		Map<String, Object> body = new HashMap<>();
		body.put("branchId", sedeSur);
		body.put("userId", userId);
		body.put("planId", plan);
		body.put("paymentMethod", method);
		body.put("paymentReference", reference);
		return body;
	}

	private ResultActions sell(Map<String, Object> body) throws Exception {
		return send(post("/api/v1/staff/memberships"), body, tokenTaquilla);
	}

	private String idOf(ResultActions result) throws Exception {
		return jsonMapper.readTree(result.andReturn().getResponse().getContentAsString()).get("id").asString();
	}

	private ResultActions daily(String bearer) throws Exception {
		return send(get("/api/v1/staff/payments/daily?branchId=" + sedeSur), null, bearer);
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void cadaVentaQuedaComoPagoConSuMedioYQuienLoRecibio() throws Exception {
		String membership = idOf(sell(sale(ana, "CASH", null)).andExpect(status().isCreated()));

		Map<String, Object> pago = jdbc.queryForMap("SELECT * FROM payments WHERE membership_id = ?::uuid", membership);
		assertThat(pago).containsEntry("channel", "DESK").containsEntry("method", "CASH")
				.containsEntry("amount_cop", 90000L).containsEntry("status", "COMPLETED")
				.containsEntry("received_by", taquilla).containsEntry("branch_id", sedeSur)
				.containsEntry("user_id", ana);
		assertThat(jdbc.queryForObject("""
				SELECT after_data->>'paymentMethod' FROM audit_logs
				WHERE action = 'MEMBERSHIP_REGISTERED' AND entity_id = ?::uuid""", String.class, membership))
				.isEqualTo("CASH");
	}

	@Test
	void elMedioDePagoEsObligatorioYUnaTransferenciaLlevaComprobante() throws Exception {
		sell(sale(ana, null, null)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("PAYMENT_METHOD_REQUIRED"));
		sell(sale(ana, "TRANSFER", "  ")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("PAYMENT_REFERENCE_REQUIRED"));
		sell(sale(ana, "CHEQUE", null)).andExpect(status().isBadRequest());
		assertThat(jdbc.queryForObject("SELECT count(*) FROM payments", Integer.class)).isZero();

		sell(sale(ana, "TRANSFER", "TRX-0001")).andExpect(status().isCreated());
		assertThat(jdbc.queryForObject("SELECT reference FROM payments WHERE user_id = ?", String.class, ana))
				.isEqualTo("TRX-0001");
	}

	@Test
	void laCajaDelDiaSumaPorMedioYPorEmpleado() throws Exception {
		sell(sale(ana, "CASH", null)).andExpect(status().isCreated());
		sell(sale(beto, "TRANSFER", "TRX-0002")).andExpect(status().isCreated());

		daily(tokenTaquilla)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.branchName").value("Sede Sur Caja"))
				.andExpect(jsonPath("$.date").value(TODAY.toString()))
				.andExpect(jsonPath("$.totalsByMethod.CASH").value(90000))
				.andExpect(jsonPath("$.totalsByMethod.TRANSFER").value(90000))
				.andExpect(jsonPath("$.totalsByMethod.CARD").value(0))
				.andExpect(jsonPath("$.totalCop").value(180000))
				.andExpect(jsonPath("$.payments").value(2))
				.andExpect(jsonPath("$.byEmployee[0].alias").value("taquilla_1"))
				.andExpect(jsonPath("$.byEmployee[0].payments").value(2))
				.andExpect(jsonPath("$.items.length()").value(2))
				.andExpect(jsonPath("$.items[0].memberAlias").value("ana_1"))
				.andExpect(jsonPath("$.items[0].planName").value("Mensual Caja"))
				.andExpect(jsonPath("$.items[1].reference").value("TRX-0002"))
				.andExpect(jsonPath("$.items[0].documentNumber").doesNotExist());

		// Otro dia no tiene pagos; el futuro no se consulta.
		send(get("/api/v1/staff/payments/daily?branchId=" + sedeSur + "&date=" + TODAY.minusDays(1)), null,
				tokenTaquilla).andExpect(jsonPath("$.payments").value(0));
		send(get("/api/v1/staff/payments/daily?branchId=" + sedeSur + "&date=" + TODAY.plusDays(1)), null,
				tokenTaquilla).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("DATE_IN_FUTURE"));
	}

	@Test
	void laCajaSoloLaVeElPersonalDeEsaSede() throws Exception {
		daily(tokenCajaNorte).andExpect(status().isForbidden());
		daily(tokenAna).andExpect(status().isForbidden());
		daily(null).andExpect(status().isUnauthorized());
	}

	@Test
	void anularUnaMembresiaReversaSuPagoSinBorrarlo() throws Exception {
		String membership = idOf(sell(sale(ana, "CARD", null)).andExpect(status().isCreated()));
		sell(sale(beto, "CASH", null)).andExpect(status().isCreated());

		send(post("/api/v1/staff/memberships/" + membership + "/cancel"), Map.of("reason", "Cliente equivocado"),
				tokenTaquilla).andExpect(status().isOk());

		Map<String, Object> pago = jdbc.queryForMap("SELECT * FROM payments WHERE membership_id = ?::uuid", membership);
		assertThat(pago).containsEntry("status", "REVERSED").containsEntry("reversal_reason", "Cliente equivocado")
				.containsEntry("reversed_by", taquilla);
		daily(tokenTaquilla)
				.andExpect(jsonPath("$.totalCop").value(90000))
				.andExpect(jsonPath("$.totalsByMethod.CARD").value(0))
				.andExpect(jsonPath("$.payments").value(1))
				.andExpect(jsonPath("$.reversed").value(1))
				.andExpect(jsonPath("$.items.length()").value(2))
				.andExpect(jsonPath("$.items[0].status").value("REVERSED"));
	}

	@Test
	void cargarUnaMembresiaAntiguaNoEntraALaCajaDeHoy() throws Exception {
		Map<String, Object> antigua = sale(ana, null, null);
		antigua.put("startDate", TODAY.minusDays(10).toString());
		sell(antigua).andExpect(status().isCreated());

		assertThat(jdbc.queryForObject("SELECT count(*) FROM payments", Integer.class)).isZero();
		daily(tokenTaquilla).andExpect(jsonPath("$.payments").value(0));
	}

}
