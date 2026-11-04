package co.gymplatform.gymmanagement.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.TestcontainersConfiguration;
import co.gymplatform.gymmanagement.application.AuthorizationQueryService;
import co.gymplatform.gymmanagement.domain.Permissions;
import tools.jackson.databind.json.JsonMapper;

/** Autorizacion por permisos y por sede, con el panel de sedes (Tarea 6.8). */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class BranchAdminTests {

	/**
	 * No debe contener la parte local de ningun correo de estas pruebas
	 * ("admin", "jefe"...): la politica de contrasenas lo rechazaria.
	 */
	private static final String PASSWORD = "frase de acceso para el panel de sedes";

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private AuthorizationQueryService authorizationQueryService;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
	}

	private ResultActions post(String path, Object body, String token) throws Exception {
		var request = MockMvcRequestBuilders.post(path).contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(body));
		if (token != null) {
			request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
		}
		return mockMvc.perform(request);
	}

	/** Registra y activa una cuenta; devuelve su id. */
	private UUID createUser(String email, String document, String alias) throws Exception {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("email", email);
		body.put("password", PASSWORD);
		body.put("firstNames", "Persona");
		body.put("lastNames", "Prueba");
		body.put("documentType", "CC");
		body.put("documentNumber", document);
		body.put("birthDate", LocalDate.now().minusYears(40).toString());
		body.put("alias", alias);
		body.put("acceptedPolicyVersion", "2026-10");
		post("/api/v1/auth/register", body, null).andExpect(status().isAccepted());
		jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = now() WHERE email = ?", email);
		return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
	}

	private void grant(UUID userId, String role, UUID branchId) {
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, ?, ?)", userId, role, branchId);
	}

	private UUID insertBranch(String name, String slug) {
		return jdbc.queryForObject("INSERT INTO branches (name, slug, status) VALUES (?, ?, 'ACTIVE') RETURNING id",
				UUID.class, name, slug);
	}

	private String login(String email) throws Exception {
		String json = post("/api/v1/auth/login", Map.of("email", email, "password", PASSWORD), null)
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("accessToken").asString();
	}

	private Map<String, Object> newBranch(String name, String slug) {
		return Map.of("name", name, "slug", slug, "city", "Armenia");
	}

	@Test
	void unAdministradorDelGimnasioCreaUnaSedeYQuedaAuditada() throws Exception {
		UUID admin = createUser("admin@ejemplo.com", "6000000001", "admin_gym1");
		grant(admin, "GYM_ADMIN", null);
		String token = login("admin@ejemplo.com");

		post("/api/v1/admin/branches", newBranch("Sede Prueba Norte", "prueba-norte"), token)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.slug").value("prueba-norte"))
				.andExpect(jsonPath("$.status").value("ACTIVE"));

		// La sede nueva aparece en la API publica.
		mockMvc.perform(get("/api/v1/branches/prueba-norte")).andExpect(status().isOk());
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM audit_logs WHERE action = 'BRANCH_CREATED' AND actor_user_id = ?",
				Integer.class, admin)).isEqualTo(1);
	}

	@Test
	void unMiembroComunRecibe403() throws Exception {
		createUser("miembro@ejemplo.com", "6000000002", "miembro_1");
		String token = login("miembro@ejemplo.com");

		post("/api/v1/admin/branches", newBranch("Sede Pirata", "sede-pirata"), token)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(get("/api/v1/admin/branches").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isForbidden());
	}

	@Test
	void sinSesionRecibe401() throws Exception {
		post("/api/v1/admin/branches", newBranch("Sede X", "sede-x"), null)
				.andExpect(status().isUnauthorized());
	}

	@Test
	void unAdministradorDeSedeNoPuedeCrearSedes() throws Exception {
		UUID branch = insertBranch("Sede Uno", "sede-uno");
		UUID branchAdmin = createUser("jefe@ejemplo.com", "6000000003", "jefe_sede");
		grant(branchAdmin, "BRANCH_ADMIN", branch);
		String token = login("jefe@ejemplo.com");

		post("/api/v1/admin/branches", newBranch("Sede Dos", "sede-dos"), token)
				.andExpect(status().isForbidden());
	}

	@Test
	void losPermisosDeUnRolDeSedeSoloValenEnEsaSede() throws Exception {
		UUID sedeA = insertBranch("Sede A", "sede-a");
		UUID sedeB = insertBranch("Sede B", "sede-b");
		UUID branchAdmin = createUser("jefa@ejemplo.com", "6000000004", "jefa_sede");
		grant(branchAdmin, "BRANCH_ADMIN", sedeA);

		assertThat(authorizationQueryService.hasPermission(branchAdmin, Permissions.CLASSES_MANAGE, sedeA)).isTrue();
		assertThat(authorizationQueryService.hasPermission(branchAdmin, Permissions.CLASSES_MANAGE, sedeB)).isFalse();
		assertThat(authorizationQueryService.hasPermission(branchAdmin, Permissions.CLASSES_MANAGE, null)).isFalse();
	}

	@Test
	void unRolGlobalValeEnTodasLasSedes() throws Exception {
		UUID sedeA = insertBranch("Sede A", "sede-a");
		UUID admin = createUser("admin@ejemplo.com", "6000000001", "admin_gym1");
		grant(admin, "GYM_ADMIN", null);

		assertThat(authorizationQueryService.hasPermission(admin, Permissions.CLASSES_MANAGE, sedeA)).isTrue();
		assertThat(authorizationQueryService.hasPermission(admin, Permissions.BRANCHES_MANAGE, null)).isTrue();
	}

	@Test
	void quitarElRolTieneEfectoInmediatoConElMismoToken() throws Exception {
		UUID admin = createUser("admin@ejemplo.com", "6000000001", "admin_gym1");
		grant(admin, "GYM_ADMIN", null);
		String token = login("admin@ejemplo.com");
		post("/api/v1/admin/branches", newBranch("Sede Uno", "sede-uno"), token).andExpect(status().isCreated());

		jdbc.update("UPDATE user_roles SET revoked_at = now() WHERE user_id = ? AND role_code = 'GYM_ADMIN'", admin);

		post("/api/v1/admin/branches", newBranch("Sede Dos", "sede-dos"), token).andExpect(status().isForbidden());
	}

	@Test
	void desactivarUnaSedeLaOcultaDelPublicoPeroNoDelPanel() throws Exception {
		UUID admin = createUser("admin@ejemplo.com", "6000000001", "admin_gym1");
		grant(admin, "GYM_ADMIN", null);
		String token = login("admin@ejemplo.com");
		String json = post("/api/v1/admin/branches", newBranch("Sede Temporal", "sede-temporal"), token)
				.andReturn().getResponse().getContentAsString();
		String id = jsonMapper.readTree(json).get("id").asString();

		post("/api/v1/admin/branches/" + id + "/deactivate", Map.of("reason", "Cierre temporal"), token)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.branch.status").value("INACTIVE"));

		mockMvc.perform(get("/api/v1/branches/sede-temporal")).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/v1/admin/branches").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[?(@.slug == 'sede-temporal')].status").value("INACTIVE"));
	}

	@Test
	void unIdentificadorRepetidoResponde409() throws Exception {
		UUID admin = createUser("admin@ejemplo.com", "6000000001", "admin_gym1");
		grant(admin, "GYM_ADMIN", null);
		String token = login("admin@ejemplo.com");
		post("/api/v1/admin/branches", newBranch("Sede Uno", "sede-uno"), token).andExpect(status().isCreated());

		post("/api/v1/admin/branches", newBranch("Otra Sede", "sede-uno"), token)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("BRANCH_SLUG_TAKEN"));
		post("/api/v1/admin/branches", newBranch("SEDE UNO", "sede-uno-bis"), token)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("BRANCH_NAME_TAKEN"));
	}

}
