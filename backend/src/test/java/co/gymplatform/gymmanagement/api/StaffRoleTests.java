package co.gymplatform.gymmanagement.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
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
import co.gymplatform.gymmanagement.application.AuthorizationQueryService;
import co.gymplatform.gymmanagement.domain.Permissions;
import tools.jackson.databind.json.JsonMapper;

/** Asignacion y revocacion de roles de personal (Tarea 7.2). */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class StaffRoleTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas del equipo de trabajo";

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private AuthorizationQueryService authorizationQueryService;

	private MockMvc mockMvc;

	private UUID sedeCentro;
	private UUID sedeSur;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sedeCentro = insertBranch("Sede Centro Prueba", "centro-prueba");
		sedeSur = insertBranch("Sede Sur Prueba", "sur-prueba");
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

	private UUID createUser(String email, String document, String alias, boolean activate) throws Exception {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("email", email);
		body.put("password", PASSWORD);
		body.put("firstNames", "Persona");
		body.put("lastNames", "Prueba");
		body.put("documentType", "CC");
		body.put("documentNumber", document);
		body.put("birthDate", LocalDate.now().minusYears(35).toString());
		body.put("alias", alias);
		body.put("acceptedPolicyVersion", "2026-10");
		post("/api/v1/auth/register", body, null).andExpect(status().isAccepted());
		if (activate) {
			jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = now() WHERE email = ?", email);
		}
		return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
	}

	private UUID createUser(String email, String document, String alias) throws Exception {
		return createUser(email, document, alias, true);
	}

	private void grantDirect(UUID userId, String role, UUID branchId) {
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

	private static Map<String, Object> grantBody(String email, String role, UUID branchId) {
		Map<String, Object> body = new HashMap<>();
		body.put("email", email);
		body.put("role", role);
		body.put("branchId", branchId);
		return body;
	}

	/** Administrador general listo para usar; devuelve su token. */
	private String gymAdminToken() throws Exception {
		UUID admin = createUser("gerente@ejemplo.com", "7000000001", "gerente_1");
		grantDirect(admin, "GYM_ADMIN", null);
		return login("gerente@ejemplo.com");
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void elAdministradorGeneralAsignaRecepcionEnUnaSedeYQuedaAuditado() throws Exception {
		String token = gymAdminToken();
		UUID recep = createUser("taquilla@ejemplo.com", "7000000002", "taquilla_1");

		post("/api/v1/admin/staff-roles", grantBody("TAQUILLA@ejemplo.com", "RECEPTIONIST", sedeCentro), token)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.alias").value("taquilla_1"))
				.andExpect(jsonPath("$.role").value("RECEPTIONIST"))
				.andExpect(jsonPath("$.branchId").value(sedeCentro.toString()));

		// El permiso vale en esa sede y en ninguna otra.
		assertThat(authorizationQueryService.hasPermission(recep, Permissions.MEMBERSHIPS_REGISTER, sedeCentro))
				.isTrue();
		assertThat(authorizationQueryService.hasPermission(recep, Permissions.MEMBERSHIPS_REGISTER, sedeSur))
				.isFalse();
		Map<String, Object> audit = jdbc.queryForMap("""
				SELECT branch_id, after_data->>'role' AS role, after_data->>'userId' AS user_id
				FROM audit_logs WHERE action = 'STAFF_ROLE_GRANTED'""");
		assertThat(audit.get("branch_id")).isEqualTo(sedeCentro);
		assertThat(audit.get("role")).isEqualTo("RECEPTIONIST");
		assertThat(audit.get("user_id")).isEqualTo(recep.toString());
	}

	@Test
	void unAdministradorDeSedeSoloAsignaRecepcionEnSuPropiaSede() throws Exception {
		UUID jefe = createUser("jefatura@ejemplo.com", "7000000003", "jefatura_1");
		grantDirect(jefe, "BRANCH_ADMIN", sedeCentro);
		createUser("taquilla@ejemplo.com", "7000000002", "taquilla_1");
		String token = login("jefatura@ejemplo.com");

		post("/api/v1/admin/staff-roles", grantBody("taquilla@ejemplo.com", "RECEPTIONIST", sedeCentro), token)
				.andExpect(status().isCreated());
		post("/api/v1/admin/staff-roles", grantBody("taquilla@ejemplo.com", "RECEPTIONIST", sedeSur), token)
				.andExpect(status().isForbidden());
		post("/api/v1/admin/staff-roles", grantBody("taquilla@ejemplo.com", "BRANCH_ADMIN", sedeCentro), token)
				.andExpect(status().isForbidden());
		post("/api/v1/admin/staff-roles", grantBody("taquilla@ejemplo.com", "GYM_ADMIN", null), token)
				.andExpect(status().isForbidden());
	}

	@Test
	void unMiembroComunNoPuedeDarseNingunRol() throws Exception {
		createUser("socio@ejemplo.com", "7000000004", "socio_1");
		String token = login("socio@ejemplo.com");

		post("/api/v1/admin/staff-roles", grantBody("socio@ejemplo.com", "GYM_ADMIN", null), token)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(get("/api/v1/admin/staff-roles").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isForbidden());
	}

	@Test
	void nadiePuedeCambiarSusPropiosRoles() throws Exception {
		String token = gymAdminToken();

		post("/api/v1/admin/staff-roles", grantBody("gerente@ejemplo.com", "BRANCH_ADMIN", sedeCentro), token)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("SELF_ROLE_CHANGE"));

		UUID propia = jdbc.queryForObject(
				"SELECT ur.id FROM user_roles ur JOIN users u ON u.id = ur.user_id "
						+ "WHERE u.email = 'gerente@ejemplo.com' AND ur.role_code = 'GYM_ADMIN'", UUID.class);
		post("/api/v1/admin/staff-roles/" + propia + "/revoke", Map.of(), token)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("SELF_ROLE_CHANGE"));
	}

	@Test
	void rechazaCombinacionesInvalidasDeRolYSede() throws Exception {
		String token = gymAdminToken();
		createUser("taquilla@ejemplo.com", "7000000002", "taquilla_1");

		post("/api/v1/admin/staff-roles", grantBody("taquilla@ejemplo.com", "INSTRUCTOR", sedeCentro), token)
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ROLE_NOT_ASSIGNABLE"));
		post("/api/v1/admin/staff-roles", grantBody("taquilla@ejemplo.com", "MEMBER", null), token)
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ROLE_NOT_ASSIGNABLE"));
		post("/api/v1/admin/staff-roles", grantBody("taquilla@ejemplo.com", "RECEPTIONIST", null), token)
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("BRANCH_REQUIRED"));
		post("/api/v1/admin/staff-roles", grantBody("taquilla@ejemplo.com", "MODERATOR", sedeCentro), token)
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("BRANCH_NOT_ALLOWED"));
		post("/api/v1/admin/staff-roles", grantBody("taquilla@ejemplo.com", "RECEPTIONIST", UUID.randomUUID()), token)
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("BRANCH_NOT_FOUND"));
	}

	@Test
	void validaLaCuentaDestino() throws Exception {
		String token = gymAdminToken();
		createUser("pendiente@ejemplo.com", "7000000005", "pendiente_1", false);
		createUser("taquilla@ejemplo.com", "7000000002", "taquilla_1");

		post("/api/v1/admin/staff-roles", grantBody("nadie@ejemplo.com", "MODERATOR", null), token)
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
		post("/api/v1/admin/staff-roles", grantBody("pendiente@ejemplo.com", "MODERATOR", null), token)
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNT_NOT_ACTIVE"));
		post("/api/v1/admin/staff-roles", grantBody("taquilla@ejemplo.com", "MODERATOR", null), token)
				.andExpect(status().isCreated());
		post("/api/v1/admin/staff-roles", grantBody("taquilla@ejemplo.com", "MODERATOR", null), token)
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ROLE_ALREADY_ASSIGNED"));
	}

	@Test
	void revocarTieneEfectoInmediatoYQuedaComoHistorial() throws Exception {
		String token = gymAdminToken();
		UUID recep = createUser("taquilla@ejemplo.com", "7000000002", "taquilla_1");
		String json = post("/api/v1/admin/staff-roles",
				grantBody("taquilla@ejemplo.com", "RECEPTIONIST", sedeCentro), token)
				.andReturn().getResponse().getContentAsString();
		String id = jsonMapper.readTree(json).get("id").asString();

		post("/api/v1/admin/staff-roles/" + id + "/revoke", Map.of(), token)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.revokedAt").isNotEmpty());

		assertThat(authorizationQueryService.hasPermission(recep, Permissions.MEMBERSHIPS_REGISTER, sedeCentro))
				.isFalse();
		// La fila no se borra: queda revocada.
		assertThat(jdbc.queryForObject("SELECT count(*) FROM user_roles WHERE id = ?::uuid AND revoked_at IS NOT NULL",
				Integer.class, id)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'STAFF_ROLE_REVOKED'",
				Integer.class)).isEqualTo(1);
		// Revocar de nuevo: ya no hay asignacion vigente.
		post("/api/v1/admin/staff-roles/" + id + "/revoke", Map.of(), token)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("ROLE_ASSIGNMENT_NOT_FOUND"));
	}

	@Test
	void unAdministradorDeSedeNoRevocaPersonalDeOtraSede() throws Exception {
		UUID jefe = createUser("jefatura@ejemplo.com", "7000000003", "jefatura_1");
		grantDirect(jefe, "BRANCH_ADMIN", sedeCentro);
		UUID recep = createUser("taquilla@ejemplo.com", "7000000002", "taquilla_1");
		grantDirect(recep, "RECEPTIONIST", sedeSur);
		UUID asignacion = jdbc.queryForObject(
				"SELECT id FROM user_roles WHERE user_id = ? AND role_code = 'RECEPTIONIST'", UUID.class, recep);
		String token = login("jefatura@ejemplo.com");

		post("/api/v1/admin/staff-roles/" + asignacion + "/revoke", Map.of(), token)
				.andExpect(status().isForbidden());
	}

	@Test
	void elListadoPorSedeSoloMuestraEsaSedeYNoIncluyeDatosPrivados() throws Exception {
		UUID jefe = createUser("jefatura@ejemplo.com", "7000000003", "jefatura_1");
		grantDirect(jefe, "BRANCH_ADMIN", sedeCentro);
		UUID recepSur = createUser("taquilla@ejemplo.com", "7000000002", "taquilla_1");
		grantDirect(recepSur, "RECEPTIONIST", sedeSur);
		String token = login("jefatura@ejemplo.com");

		mockMvc.perform(get("/api/v1/admin/staff-roles").param("branchId", sedeCentro.toString())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].alias").value("jefatura_1"))
				.andExpect(jsonPath("$[0].email").doesNotExist())
				.andExpect(jsonPath("$[0].documentNumber").doesNotExist());
		mockMvc.perform(get("/api/v1/admin/staff-roles").param("branchId", sedeSur.toString())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/v1/admin/staff-roles").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isForbidden());
	}

}
