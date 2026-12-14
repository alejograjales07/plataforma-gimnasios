package co.gymplatform.memberships.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import co.gymplatform.memberships.domain.DurationUnit;
import co.gymplatform.memberships.domain.MembershipCalendar;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Venta de membresias en recepcion (Tarea 7.5). Las fechas exactas del
 * calendario se prueban en MembershipCalendarTests; aqui se prueba que la
 * venta use HOY en la zona del gimnasio y encadene renovaciones.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class MembershipSalesTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de venta en recepcion";

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	private MockMvc mockMvc;

	private LocalDate today;
	private UUID sedeCentro;
	private UUID sedeSur;
	private UUID planMensual;
	private UUID planTicketera;
	private UUID socio;
	private UUID taquilla;
	private String recepcion;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		// En las pruebas no hay gym_settings: se usa la zona por defecto.
		today = LocalDate.now(ZoneId.of("America/Bogota"));
		sedeCentro = insertBranch("Sede Centro Ventas", "centro-ventas");
		sedeSur = insertBranch("Sede Sur Ventas", "sur-ventas");
		planMensual = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_V', 'Mensual Ventas', 'TIME_BASED', 'MONTHS', 1, 'HOME_BRANCH', 90000) RETURNING id""",
				UUID.class);
		planTicketera = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, visits_included,
				                              branch_access, price_cop)
				VALUES ('TICKETERA_V', 'Ticketera Ventas', 'VISIT_PACK', 'DAYS', 30, 15, 'ALL_BRANCHES', 70000)
				RETURNING id""", UUID.class);
		socio = createUser("socio@ejemplo.com", "9100000001", "socio_1");
		taquilla = createUser("taquilla@ejemplo.com", "9100000002", "taquilla_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'RECEPTIONIST', ?)", taquilla,
				sedeCentro);
		verify(socio);
		recepcion = login("taquilla@ejemplo.com");
	}

	// ---------------------------------------------------------------- ayudas

	private ResultActions post(String path, Object body, String token) throws Exception {
		var request = MockMvcRequestBuilders.post(path).contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(body));
		if (token != null) {
			request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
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

	private void verify(UUID userId) {
		jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", userId, taquilla, sedeCentro);
	}

	private String login(String email) throws Exception {
		String json = post("/api/v1/auth/login", Map.of("email", email, "password", PASSWORD), null)
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("accessToken").asString();
	}

	private UUID insertBranch(String name, String slug) {
		return jdbc.queryForObject("INSERT INTO branches (name, slug, status) VALUES (?, ?, 'ACTIVE') RETURNING id",
				UUID.class, name, slug);
	}

	private Map<String, Object> sale(UUID userId, UUID planId) {
		Map<String, Object> body = new HashMap<>();
		body.put("branchId", sedeCentro);
		body.put("userId", userId);
		body.put("planId", planId);
		body.put("paymentMethod", "CASH");
		return body;
	}

	private JsonNode register(Map<String, Object> body) throws Exception {
		String json = post("/api/v1/staff/memberships", body, recepcion).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json);
	}

	private ResultActions expectError(Map<String, Object> body, int status, String code) throws Exception {
		return post("/api/v1/staff/memberships", body, recepcion)
				.andExpect(status().is(status))
				.andExpect(jsonPath("$.code").value(code));
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void unaMensualidadEmpiezaHoyEnLaZonaDelGimnasioYQuedaAuditada() throws Exception {
		Map<String, Object> body = sale(socio, planMensual);
		body.put("paymentReference", "TIQUETE-0001");

		JsonNode m = register(body);

		assertThat(m.get("startDate").asString()).isEqualTo(today.toString());
		assertThat(m.get("endDate").asString())
				.isEqualTo(MembershipCalendar.endDate(today, DurationUnit.MONTHS, 1).toString());
		assertThat(m.get("priceCop").asLong()).isEqualTo(90000);
		// HOME_BRANCH sin indicar sede: la sede del cliente es la de venta.
		assertThat(m.get("homeBranchId").asString()).isEqualTo(sedeCentro.toString());
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM audit_logs
				WHERE action = 'MEMBERSHIP_REGISTERED' AND branch_id = ? AND actor_user_id = ?""",
				Integer.class, sedeCentro, taquilla)).isEqualTo(1);
	}

	@Test
	void unPagoAnticipadoEmpiezaAlDiaSiguienteDelVencimiento() throws Exception {
		JsonNode primera = register(sale(socio, planMensual));
		JsonNode segunda = register(sale(socio, planMensual));

		LocalDate finPrimera = LocalDate.parse(primera.get("endDate").asString());
		assertThat(segunda.get("startDate").asString()).isEqualTo(finPrimera.plusDays(1).toString());
	}

	@Test
	void cambiarElPrecioDelPlanNoAlteraLoQueElClienteYaPago() throws Exception {
		JsonNode m = register(sale(socio, planMensual));

		jdbc.update("UPDATE membership_plans SET price_cop = 99000 WHERE id = ?", planMensual);

		mockMvc.perform(get("/api/v1/staff/members/" + socio + "/memberships").param("branchId", sedeCentro.toString())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + recepcion))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].id").value(m.get("id").asString()))
				.andExpect(jsonPath("$[0].priceCop").value(90000));
		assertThat(jdbc.queryForObject("SELECT plan_snapshot->>'priceCop' FROM memberships WHERE user_id = ?",
				String.class, socio)).isEqualTo("90000");
	}

	@Test
	void unaTicketeraCopiaSusEntradasYDura30DiasContandoElDeCompra() throws Exception {
		JsonNode m = register(sale(socio, planTicketera));

		assertThat(m.get("visitsIncluded").asInt()).isEqualTo(15);
		assertThat(m.get("visitsUsed").asInt()).isZero();
		assertThat(m.get("endDate").asString()).isEqualTo(today.plusDays(29).toString());
		assertThat(m.get("homeBranchId").isNull()).isTrue();
	}

	@Test
	void reglasDeVenta() throws Exception {
		UUID sinVincular = createUser("pendiente@ejemplo.com", "9100000003", "pendiente_1");
		expectError(sale(sinVincular, planMensual), 400, "MEMBER_NOT_VERIFIED");

		expectError(sale(taquilla, planMensual), 400, "SELF_REGISTRATION");

		Map<String, Object> sedeQueNoAplica = sale(socio, planTicketera);
		sedeQueNoAplica.put("homeBranchId", sedeSur);
		expectError(sedeQueNoAplica, 400, "HOME_BRANCH_NOT_ALLOWED");

		Map<String, Object> entradasEnMensual = sale(socio, planMensual);
		entradasEnMensual.put("visitsUsed", 2);
		expectError(entradasEnMensual, 400, "INVALID_VISITS_USED");

		expectError(sale(socio, UUID.randomUUID()), 404, "PLAN_NOT_FOUND");

		// Plan nuevo (nunca leido en esta transaccion): Hibernate no tiene una copia en memoria.
		UUID retirado = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access,
				                              price_cop, is_active)
				VALUES ('RETIRADO_V', 'Plan Retirado', 'TIME_BASED', 'MONTHS', 1, 'ALL_BRANCHES', 50000, false)
				RETURNING id""", UUID.class);
		expectError(sale(socio, retirado), 400, "PLAN_INACTIVE");
	}

	@Test
	void recepcionDeOtraSedeYMiembrosNoPuedenVender() throws Exception {
		Map<String, Object> enOtraSede = sale(socio, planMensual);
		enOtraSede.put("branchId", sedeSur);
		post("/api/v1/staff/memberships", enOtraSede, recepcion).andExpect(status().isForbidden());

		String miembro = login("socio@ejemplo.com");
		post("/api/v1/staff/memberships", sale(socio, planMensual), miembro).andExpect(status().isForbidden());
		post("/api/v1/staff/memberships", sale(socio, planMensual), null).andExpect(status().isUnauthorized());
	}

	@Test
	void cargarUnaMembresiaQueElClienteYaTeniaRespetaSusFechasYEntradas() throws Exception {
		Map<String, Object> existente = sale(socio, planTicketera);
		existente.put("startDate", today.minusDays(10).toString());
		existente.put("visitsUsed", 4);

		JsonNode m = register(existente);

		assertThat(m.get("startDate").asString()).isEqualTo(today.minusDays(10).toString());
		assertThat(m.get("endDate").asString()).isEqualTo(today.plusDays(19).toString());
		assertThat(m.get("visitsUsed").asInt()).isEqualTo(4);
		assertThat(jdbc.queryForObject(
				"SELECT after_data->>'manual' FROM audit_logs WHERE action = 'MEMBERSHIP_REGISTERED'", String.class))
				.isEqualTo("true");

		// Una segunda carga que se cruza con la anterior se rechaza.
		Map<String, Object> cruzada = sale(socio, planMensual);
		cruzada.put("startDate", today.minusDays(5).toString());
		expectError(cruzada, 409, "MEMBERSHIP_OVERLAP");

		Map<String, Object> muyAntigua = sale(socio, planMensual);
		muyAntigua.put("startDate", today.minusYears(2).toString());
		expectError(muyAntigua, 400, "INVALID_START_DATE");

		Map<String, Object> todasUsadas = sale(socio, planTicketera);
		todasUsadas.put("startDate", today.plusDays(25).toString());
		todasUsadas.put("visitsUsed", 15);
		expectError(todasUsadas, 400, "INVALID_VISITS_USED");
	}

	@Test
	void anularExigeMotivoLiberaLasFechasYNoSeRepite() throws Exception {
		String id = register(sale(socio, planMensual)).get("id").asString();

		post("/api/v1/staff/memberships/" + id + "/cancel", Map.of("reason", " "), recepcion)
				.andExpect(status().isBadRequest());
		post("/api/v1/staff/memberships/" + id + "/cancel", Map.of("reason", "Se registró al cliente equivocado"),
				recepcion)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.cancelled").value(true));
		post("/api/v1/staff/memberships/" + id + "/cancel", Map.of("reason", "Otra vez"), recepcion)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("MEMBERSHIP_ALREADY_CANCELLED"));

		// Las fechas quedan libres: la nueva venta vuelve a empezar hoy.
		assertThat(register(sale(socio, planMensual)).get("startDate").asString()).isEqualTo(today.toString());
		assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'MEMBERSHIP_CANCELLED'",
				Integer.class)).isEqualTo(1);
	}

}
