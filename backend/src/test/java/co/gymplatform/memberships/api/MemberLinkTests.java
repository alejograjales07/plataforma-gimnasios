package co.gymplatform.memberships.api;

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
import tools.jackson.databind.json.JsonMapper;

/** Vinculacion presencial de cuentas (Tarea 7.4). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class MemberLinkTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de vinculacion presencial";

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	private MockMvc mockMvc;

	private UUID sedeCentro;
	private UUID sedeSur;
	private UUID socio;
	private String recepcion;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sedeCentro = insertBranch("Sede Centro Vinculo", "centro-vinculo");
		sedeSur = insertBranch("Sede Sur Vinculo", "sur-vinculo");
		socio = createUser("socio@ejemplo.com", "CC", "9000000001", "socio_1", true);
		UUID taquilla = createUser("taquilla@ejemplo.com", "CC", "9000000002", "taquilla_1", true);
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'RECEPTIONIST', ?)", taquilla,
				sedeCentro);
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

	private UUID createUser(String email, String docType, String document, String alias, boolean activate)
			throws Exception {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("email", email);
		body.put("password", PASSWORD);
		body.put("firstNames", "Persona");
		body.put("lastNames", "De Prueba");
		body.put("documentType", docType);
		body.put("documentNumber", document);
		body.put("birthDate", LocalDate.now().minusYears(28).toString());
		body.put("alias", alias);
		body.put("acceptedPolicyVersion", "2026-10");
		post("/api/v1/auth/register", body, null).andExpect(status().isAccepted());
		if (activate) {
			jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = now() WHERE email = ?", email);
		}
		return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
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

	private ResultActions lookup(String query, UUID branch, String token) throws Exception {
		return post("/api/v1/staff/members/lookup", Map.of("branchId", branch, "query", query), token);
	}

	private ResultActions decide(UUID userId, UUID branch, String decision, String docType, String docNumber,
			String externalId, String notes, String token) throws Exception {
		Map<String, Object> body = new HashMap<>();
		body.put("branchId", branch);
		body.put("decision", decision);
		body.put("documentType", docType);
		body.put("documentNumber", docNumber);
		body.put("externalClientId", externalId);
		body.put("notes", notes);
		return post("/api/v1/staff/members/" + userId + "/verification", body, token);
	}

	private String myStatus(String token) throws Exception {
		String json = mockMvc.perform(get("/api/v1/me/verification").header(HttpHeaders.AUTHORIZATION,
				"Bearer " + token)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("status").asString();
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void unaCuentaNuevaEstaPendienteDeVinculacion() throws Exception {
		assertThat(myStatus(login("socio@ejemplo.com"))).isEqualTo("PENDING");
	}

	@Test
	void recepcionVinculaConElDocumentoFisicoSinVerElNumeroGuardado() throws Exception {
		lookup("socio_1", sedeCentro, recepcion)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.userId").value(socio.toString()))
				.andExpect(jsonPath("$.firstNames").value("Persona"))
				.andExpect(jsonPath("$.documentType").value("CC"))
				.andExpect(jsonPath("$.documentLastDigits").value("001"))
				.andExpect(jsonPath("$.documentNumber").doesNotExist())
				.andExpect(jsonPath("$.verificationStatus").value("PENDING"));

		// Recepcion digita el numero como aparece en el documento fisico, con puntos.
		decide(socio, sedeCentro, "VERIFIED", "CC", "9.000.000.001", "CLI-0001", null, recepcion)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("VERIFIED"));

		assertThat(myStatus(login("socio@ejemplo.com"))).isEqualTo("VERIFIED");
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM audit_logs
				WHERE action IN ('MEMBER_LOOKUP', 'MEMBER_VERIFIED') AND entity_id = ? AND branch_id = ?""",
				Integer.class, socio, sedeCentro)).isEqualTo(2);
		// La auditoria nunca guarda el numero de documento.
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM audit_logs WHERE coalesce(after_data::text, '') LIKE '%9000000001%'",
				Integer.class)).isZero();
	}

	@Test
	void unDocumentoQueNoCoincideNoVincula() throws Exception {
		decide(socio, sedeCentro, "VERIFIED", "CC", "9000000999", null, null, recepcion)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("DOCUMENT_MISMATCH"));
		// Mismo numero, otro tipo de documento: tampoco.
		decide(socio, sedeCentro, "VERIFIED", "CE", "9000000001", null, null, recepcion)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("DOCUMENT_MISMATCH"));
		decide(socio, sedeCentro, "VERIFIED", null, null, null, null, recepcion)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("DOCUMENT_REQUIRED"));

		assertThat(myStatus(login("socio@ejemplo.com"))).isEqualTo("PENDING");
	}

	@Test
	void unRechazoExigeMotivoYPuedeCorregirseDespues() throws Exception {
		decide(socio, sedeCentro, "REJECTED", null, null, null, "  ", recepcion)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("NOTES_REQUIRED"));
		decide(socio, sedeCentro, "REJECTED", null, null, null, "No presentó documento", recepcion)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("REJECTED"));

		decide(socio, sedeCentro, "VERIFIED", "CC", "9000000001", null, null, recepcion)
				.andExpect(status().isOk());

		assertThat(myStatus(login("socio@ejemplo.com"))).isEqualTo("VERIFIED");
		assertThat(jdbc.queryForObject(
				"SELECT before_data->>'status' FROM audit_logs WHERE action = 'MEMBER_VERIFIED'", String.class))
				.isEqualTo("REJECTED");
	}

	@Test
	void recepcionDeOtraSedeYMiembrosNoPuedenVincular() throws Exception {
		lookup("socio_1", sedeSur, recepcion).andExpect(status().isForbidden());
		decide(socio, sedeSur, "VERIFIED", "CC", "9000000001", null, null, recepcion)
				.andExpect(status().isForbidden());

		String miembro = login("socio@ejemplo.com");
		lookup("taquilla_1", sedeCentro, miembro).andExpect(status().isForbidden());
		decide(socio, sedeCentro, "VERIFIED", "CC", "9000000001", null, null, miembro)
				.andExpect(status().isForbidden());
		lookup("socio_1", sedeCentro, null).andExpect(status().isUnauthorized());
	}

	@Test
	void nadieVinculaSuPropiaCuenta() throws Exception {
		UUID taquilla = jdbc.queryForObject("SELECT id FROM users WHERE email = 'taquilla@ejemplo.com'", UUID.class);

		decide(taquilla, sedeCentro, "VERIFIED", "CC", "9000000002", null, null, recepcion)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("SELF_VERIFICATION"));
	}

	@Test
	void laBusquedaEsExactaYNoAceptaCuentasSinCorreoVerificado() throws Exception {
		lookup("socio", sedeCentro, recepcion)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"));
		lookup("SOCIO@EJEMPLO.COM", sedeCentro, recepcion)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.alias").value("socio_1"));

		UUID pendiente = createUser("pendiente@ejemplo.com", "CC", "9000000003", "pendiente_1", false);
		lookup("pendiente_1", sedeCentro, recepcion)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.accountActive").value(false));
		decide(pendiente, sedeCentro, "VERIFIED", "CC", "9000000003", null, null, recepcion)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("ACCOUNT_NOT_ACTIVE"));
	}

	@Test
	void elIdentificadorDelSistemaDelGimnasioNoSeRepite() throws Exception {
		UUID socia = createUser("socia@ejemplo.com", "CE", "AB12345", "socia_2", true);
		decide(socio, sedeCentro, "VERIFIED", "CC", "9000000001", "CLI-0001", null, recepcion)
				.andExpect(status().isOk());

		decide(socia, sedeCentro, "VERIFIED", "CE", "ab12345", "CLI-0001", null, recepcion)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("EXTERNAL_ID_TAKEN"));
		decide(socia, sedeCentro, "VERIFIED", "CE", "ab12345", "CLI-0002", null, recepcion)
				.andExpect(status().isOk());
	}

}
