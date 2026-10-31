package co.gymplatform.identity.api;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Gestion de sesiones: listar, cerrar una y cerrar todas (Tarea 6.6). */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class SessionManagementTests {

	private static final String PASSWORD = "frase de acceso para las sesiones";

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

	private ResultActions postJson(String path, Object body) throws Exception {
		return mockMvc.perform(MockMvcRequestBuilders.post(path)
				.contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(body)));
	}

	private void registerActive(String email, String document, String alias) throws Exception {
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
		postJson("/api/v1/auth/register", body).andExpect(status().isAccepted());
		jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = now() WHERE email = ?", email);
	}

	private JsonNode login(String email, String device) throws Exception {
		String json = postJson("/api/v1/auth/login", Map.of("email", email, "password", PASSWORD, "deviceName", device))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json);
	}

	private static String bearer(JsonNode tokens) {
		return "Bearer " + tokens.get("accessToken").asString();
	}

	private ResultActions listSessions(JsonNode tokens) throws Exception {
		return mockMvc.perform(get("/api/v1/me/sessions").header(HttpHeaders.AUTHORIZATION, bearer(tokens)));
	}

	@Test
	void listaLosDispositivosYMarcaElActual() throws Exception {
		registerActive("ana@ejemplo.com", "4000000001", "ana_s");
		JsonNode phone = login("ana@ejemplo.com", "iPhone");
		login("ana@ejemplo.com", "Computador");

		listSessions(phone)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(2))
				.andExpect(jsonPath("$[?(@.deviceName == 'iPhone')].current").value(true))
				.andExpect(jsonPath("$[?(@.deviceName == 'Computador')].current").value(false));
	}

	@Test
	void cerrarOtraSesionLaDejaSinAcceso() throws Exception {
		registerActive("ana@ejemplo.com", "4000000001", "ana_s");
		JsonNode phone = login("ana@ejemplo.com", "iPhone");
		JsonNode computer = login("ana@ejemplo.com", "Computador");

		String json = listSessions(phone).andReturn().getResponse().getContentAsString();
		String computerSessionId = null;
		for (JsonNode session : jsonMapper.readTree(json)) {
			if (session.get("deviceName").asString().equals("Computador")) {
				computerSessionId = session.get("id").asString();
			}
		}

		mockMvc.perform(delete("/api/v1/me/sessions/" + computerSessionId)
				.header(HttpHeaders.AUTHORIZATION, bearer(phone)))
				.andExpect(status().isNoContent());

		// El computador pierde el acceso y no puede renovar.
		listSessions(computer).andExpect(status().isUnauthorized());
		postJson("/api/v1/auth/refresh", Map.of("refreshToken", computer.get("refreshToken").asString()))
				.andExpect(status().isUnauthorized());
		// El telefono sigue funcionando.
		listSessions(phone).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
	}

	@Test
	void cerrarTodasExceptoLaActualConservaSoloEsta() throws Exception {
		registerActive("ana@ejemplo.com", "4000000001", "ana_s");
		JsonNode phone = login("ana@ejemplo.com", "iPhone");
		JsonNode computer = login("ana@ejemplo.com", "Computador");
		JsonNode tablet = login("ana@ejemplo.com", "Tableta");

		mockMvc.perform(delete("/api/v1/me/sessions").param("exceptCurrent", "true")
				.header(HttpHeaders.AUTHORIZATION, bearer(phone)))
				.andExpect(status().isNoContent());

		listSessions(phone).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
		listSessions(computer).andExpect(status().isUnauthorized());
		listSessions(tablet).andExpect(status().isUnauthorized());
	}

	@Test
	void cerrarTodasIncluyeLaActual() throws Exception {
		registerActive("ana@ejemplo.com", "4000000001", "ana_s");
		JsonNode phone = login("ana@ejemplo.com", "iPhone");

		mockMvc.perform(delete("/api/v1/me/sessions").header(HttpHeaders.AUTHORIZATION, bearer(phone)))
				.andExpect(status().isNoContent());

		listSessions(phone).andExpect(status().isUnauthorized());
	}

	@Test
	void noSePuedeCerrarLaSesionDeOtraPersona() throws Exception {
		registerActive("ana@ejemplo.com", "4000000001", "ana_s");
		registerActive("beto@ejemplo.com", "4000000002", "beto_s");
		JsonNode ana = login("ana@ejemplo.com", "iPhone");
		JsonNode beto = login("beto@ejemplo.com", "Android");

		String betoJson = listSessions(beto).andReturn().getResponse().getContentAsString();
		String betoSessionId = jsonMapper.readTree(betoJson).get(0).get("id").asString();

		mockMvc.perform(delete("/api/v1/me/sessions/" + betoSessionId)
				.header(HttpHeaders.AUTHORIZATION, bearer(ana)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("SESSION_NOT_FOUND"));

		listSessions(beto).andExpect(status().isOk());
	}

}
