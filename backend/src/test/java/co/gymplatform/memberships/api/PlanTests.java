package co.gymplatform.memberships.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.TestcontainersConfiguration;
import tools.jackson.databind.json.JsonMapper;

/** Panel y catalogo publico de planes (Tarea 7.3). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class PlanTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas del catalogo de planes";

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
	}

	// ---------------------------------------------------------------- ayudas

	private ResultActions post(String path, Object body, String token) throws Exception {
		return perform(MockMvcRequestBuilders.post(path), body, token);
	}

	private ResultActions put(String path, Object body, String token) throws Exception {
		return perform(MockMvcRequestBuilders.put(path), body, token);
	}

	private ResultActions perform(MockHttpServletRequestBuilder request,
			Object body, String token) throws Exception {
		request.contentType(MediaType.APPLICATION_JSON).content(jsonMapper.writeValueAsString(body));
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

	private String login(String email) throws Exception {
		String json = post("/api/v1/auth/login", Map.of("email", email, "password", PASSWORD), null)
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("accessToken").asString();
	}

	private String gymAdminToken() throws Exception {
		UUID admin = createUser("gerente@ejemplo.com", "8000000001", "gerente_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code) VALUES (?, 'GYM_ADMIN')", admin);
		return login("gerente@ejemplo.com");
	}

	private UUID insertBranch(String name, String slug) {
		return jdbc.queryForObject("INSERT INTO branches (name, slug, status) VALUES (?, ?, 'ACTIVE') RETURNING id",
				UUID.class, name, slug);
	}

	private static Map<String, Object> mensual() {
		Map<String, Object> plan = new LinkedHashMap<>();
		plan.put("code", "MENSUAL");
		plan.put("planType", "TIME_BASED");
		plan.put("name", "Mensual");
		plan.put("description", "Acceso a una sede");
		plan.put("durationUnit", "MONTHS");
		plan.put("durationValue", 1);
		plan.put("branchAccess", "HOME_BRANCH");
		plan.put("priceCop", 90000);
		plan.put("sortOrder", 1);
		return plan;
	}

	private static Map<String, Object> ultra() {
		Map<String, Object> plan = mensual();
		plan.put("code", "PLAN_ULTRA");
		plan.put("name", "Plan Ultra");
		plan.put("description", "Ambas sedes, clases grupales y 4 invitados al mes");
		plan.put("branchAccess", "ALL_BRANCHES");
		plan.put("includesGroupClasses", true);
		plan.put("priceCop", 120000);
		plan.put("sortOrder", 2);
		return plan;
	}

	private static Map<String, Object> ticketera() {
		Map<String, Object> plan = mensual();
		plan.put("code", "TICKETERA_15");
		plan.put("planType", "VISIT_PACK");
		plan.put("name", "Ticketera Prueba");
		plan.put("description", "15 entradas redimibles en 30 días");
		plan.put("durationUnit", "DAYS");
		plan.put("durationValue", 30);
		plan.put("visitsIncluded", 15);
		plan.put("branchAccess", "ALL_BRANCHES");
		plan.put("priceCop", 70000);
		plan.put("sortOrder", 3);
		return plan;
	}

	private String createPlan(Map<String, Object> plan, String token) throws Exception {
		String json = post("/api/v1/admin/plans", plan, token).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("id").asString();
	}

	/** El cuerpo de PUT: todo menos codigo y tipo. */
	private static Map<String, Object> termsOf(Map<String, Object> plan) {
		Map<String, Object> terms = new LinkedHashMap<>(plan);
		terms.remove("code");
		terms.remove("planType");
		return terms;
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void elCatalogoPublicoMuestraLosPlanesActivosEnOrdenYSinSesion() throws Exception {
		String token = gymAdminToken();
		createPlan(ticketera(), token);
		createPlan(mensual(), token);
		createPlan(ultra(), token);

		mockMvc.perform(get("/api/v1/plans"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(3))
				.andExpect(jsonPath("$[0].code").value("MENSUAL"))
				.andExpect(jsonPath("$[0].priceCop").value(90000))
				.andExpect(jsonPath("$[1].code").value("PLAN_ULTRA"))
				.andExpect(jsonPath("$[1].includesGroupClasses").value(true))
				.andExpect(jsonPath("$[2].code").value("TICKETERA_15"))
				.andExpect(jsonPath("$[2].visitsIncluded").value(15))
				.andExpect(jsonPath("$[2].durationUnit").value("DAYS"));
		assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'PLAN_CREATED'",
				Integer.class)).isEqualTo(3);
	}

	@Test
	void unPlanConSedesSeleccionadasSoloMuestraLasSedesActivas() throws Exception {
		String token = gymAdminToken();
		UUID centro = insertBranch("Sede Centro Planes", "centro-planes");
		UUID sur = insertBranch("Sede Sur Planes", "sur-planes");
		Map<String, Object> plan = ultra();
		plan.put("branchAccess", "SELECTED_BRANCHES");
		plan.put("branchIds", List.of(centro, sur));
		createPlan(plan, token);

		// Se desactiva con el panel de sedes (no con SQL directo): en esta prueba
		// todo ocurre en UNA transaccion, y Hibernate guarda en memoria las sedes
		// que ya leyo; un UPDATE por SQL no se reflejaria en esa memoria.
		post("/api/v1/admin/branches/" + sur + "/deactivate", Map.of("reason", "Cierre de prueba"), token)
				.andExpect(status().isOk());

		mockMvc.perform(get("/api/v1/plans"))
				.andExpect(jsonPath("$[0].branches.length()").value(1))
				.andExpect(jsonPath("$[0].branches[0].slug").value("centro-planes"));
	}

	@Test
	void rechazaPlanesMalFormados() throws Exception {
		String token = gymAdminToken();

		Map<String, Object> ticketeraSinEntradas = ticketera();
		ticketeraSinEntradas.remove("visitsIncluded");
		expectError(ticketeraSinEntradas, token, 400, "INVALID_VISITS");

		Map<String, Object> mensualConEntradas = mensual();
		mensualConEntradas.put("visitsIncluded", 10);
		expectError(mensualConEntradas, token, 400, "INVALID_VISITS");

		Map<String, Object> demasiadosMeses = mensual();
		demasiadosMeses.put("durationValue", 25);
		expectError(demasiadosMeses, token, 400, "INVALID_DURATION");

		Map<String, Object> seleccionSinSedes = mensual();
		seleccionSinSedes.put("branchAccess", "SELECTED_BRANCHES");
		expectError(seleccionSinSedes, token, 400, "BRANCHES_REQUIRED");

		Map<String, Object> sedesSobrantes = mensual();
		sedesSobrantes.put("branchIds", List.of(UUID.randomUUID()));
		expectError(sedesSobrantes, token, 400, "BRANCHES_NOT_ALLOWED");

		Map<String, Object> sedeInexistente = mensual();
		sedeInexistente.put("branchAccess", "SELECTED_BRANCHES");
		sedeInexistente.put("branchIds", List.of(UUID.randomUUID()));
		expectError(sedeInexistente, token, 400, "INVALID_BRANCHES");

		Map<String, Object> precioNegativo = mensual();
		precioNegativo.put("priceCop", -1);
		expectError(precioNegativo, token, 400, "VALIDATION_FAILED");

		Map<String, Object> codigoEnMinusculas = mensual();
		codigoEnMinusculas.put("code", "mensual");
		expectError(codigoEnMinusculas, token, 400, "VALIDATION_FAILED");

		assertThat(jdbc.queryForObject("SELECT count(*) FROM membership_plans", Integer.class)).isZero();
	}

	private void expectError(Map<String, Object> plan, String token, int status, String code) throws Exception {
		post("/api/v1/admin/plans", plan, token)
				.andExpect(status().is(status))
				.andExpect(jsonPath("$.code").value(code));
	}

	@Test
	void noSeRepitenCodigosNiNombres() throws Exception {
		String token = gymAdminToken();
		createPlan(mensual(), token);

		Map<String, Object> mismoCodigo = ultra();
		mismoCodigo.put("code", "MENSUAL");
		expectError(mismoCodigo, token, 409, "PLAN_CODE_TAKEN");

		Map<String, Object> mismoNombre = ultra();
		mismoNombre.put("name", "MENSUAL");
		expectError(mismoNombre, token, 409, "PLAN_NAME_TAKEN");
	}

	@Test
	void editarElPrecioQuedaAuditadoConElValorAnteriorYElNuevo() throws Exception {
		String token = gymAdminToken();
		String id = createPlan(mensual(), token);
		Map<String, Object> cambios = termsOf(mensual());
		cambios.put("priceCop", 95000);

		put("/api/v1/admin/plans/" + id, cambios, token)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.code").value("MENSUAL"))
				.andExpect(jsonPath("$.priceCop").value(95000));

		Map<String, Object> audit = jdbc.queryForMap("""
				SELECT before_data->>'priceCop' AS antes, after_data->>'priceCop' AS despues
				FROM audit_logs WHERE action = 'PLAN_UPDATED'""");
		assertThat(audit.get("antes")).isEqualTo("90000");
		assertThat(audit.get("despues")).isEqualTo("95000");
	}

	@Test
	void unaTicketeraNoPuedeQuedarSinEntradasAlEditarla() throws Exception {
		String token = gymAdminToken();
		String id = createPlan(ticketera(), token);
		Map<String, Object> cambios = termsOf(ticketera());
		cambios.remove("visitsIncluded");

		put("/api/v1/admin/plans/" + id, cambios, token)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_VISITS"));
	}

	@Test
	void desactivarOcultaElPlanDelCatalogoPeroNoDelPanel() throws Exception {
		String token = gymAdminToken();
		String id = createPlan(mensual(), token);

		post("/api/v1/admin/plans/" + id + "/deactivate", Map.of(), token)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.active").value(false));

		mockMvc.perform(get("/api/v1/plans")).andExpect(jsonPath("$.length()").value(0));
		mockMvc.perform(get("/api/v1/admin/plans").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].active").value(false));
	}

	@Test
	void soloElAdministradorGeneralGestionaPlanes() throws Exception {
		UUID sede = insertBranch("Sede Jefatura", "sede-jefatura");
		UUID jefe = createUser("jefatura@ejemplo.com", "8000000002", "jefatura_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'BRANCH_ADMIN', ?)", jefe, sede);
		createUser("socio@ejemplo.com", "8000000003", "socio_1");

		post("/api/v1/admin/plans", mensual(), login("jefatura@ejemplo.com")).andExpect(status().isForbidden());
		String socio = login("socio@ejemplo.com");
		post("/api/v1/admin/plans", mensual(), socio).andExpect(status().isForbidden());
		mockMvc.perform(get("/api/v1/admin/plans").header(HttpHeaders.AUTHORIZATION, "Bearer " + socio))
				.andExpect(status().isForbidden());
		post("/api/v1/admin/plans", mensual(), null).andExpect(status().isUnauthorized());
	}

}
