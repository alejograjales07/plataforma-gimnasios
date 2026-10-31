package co.gymplatform.identity.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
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

/** Inicio de sesion, tokens, renovacion y cierre de sesion (Tarea 6.5). */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class AuthenticationTests {

	private static final String EMAIL = "carlos.prueba@ejemplo.com";
	private static final String PASSWORD = "frase de acceso para las pruebas";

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

	private void register(boolean activate) throws Exception {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("email", EMAIL);
		body.put("password", PASSWORD);
		body.put("firstNames", "Carlos");
		body.put("lastNames", "Prueba");
		body.put("documentType", "CC");
		body.put("documentNumber", "3000000001");
		body.put("birthDate", LocalDate.now().minusYears(28).toString());
		body.put("alias", "carlos_p");
		body.put("acceptedPolicyVersion", "2026-10");
		postJson("/api/v1/auth/register", body).andExpect(status().isAccepted());
		if (activate) {
			jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = now() WHERE email = ?", EMAIL);
		}
	}

	private JsonNode login(String password) throws Exception {
		String json = postJson("/api/v1/auth/login", Map.of("email", EMAIL, "password", password))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json);
	}

	private ResultActions me(String accessToken) throws Exception {
		return mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken));
	}

	@Test
	void conCredencialesCorrectasEntregaTokensYPermiteConsultarMe() throws Exception {
		register(true);
		JsonNode tokens = login(PASSWORD);

		assertThat(tokens.get("tokenType").asString()).isEqualTo("Bearer");
		assertThat(tokens.get("expiresIn").asLong()).isBetween(1L, 900L);
		assertThat(tokens.get("refreshToken").asString()).isNotBlank();

		me(tokens.get("accessToken").asString())
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.email").value(EMAIL))
				.andExpect(jsonPath("$.alias").value("carlos_p"))
				.andExpect(jsonPath("$.roles[0]").value("MEMBER"))
				.andExpect(jsonPath("$.permissions[0]").value("profile.self.manage"));
	}

	@Test
	void contrasenaIncorrectaYCorreoInexistenteRespondenIgual() throws Exception {
		register(true);
		postJson("/api/v1/auth/login", Map.of("email", EMAIL, "password", "contraseña equivocada 123"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
				.andExpect(jsonPath("$.detail").value("Correo o contraseña incorrectos."));
		postJson("/api/v1/auth/login", Map.of("email", "nadie@ejemplo.com", "password", PASSWORD))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
				.andExpect(jsonPath("$.detail").value("Correo o contraseña incorrectos."));

		assertThat(jdbc.queryForObject("SELECT failed_login_attempts FROM users WHERE email = ?",
				Integer.class, EMAIL)).isEqualTo(1);
	}

	@Test
	void unaCuentaSinVerificarNoPuedeIniciarSesion() throws Exception {
		register(false);
		postJson("/api/v1/auth/login", Map.of("email", EMAIL, "password", PASSWORD))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"));
	}

	@Test
	void trasCincoFallosLaCuentaSeBloqueaTemporalmente() throws Exception {
		register(true);
		for (int i = 0; i < 5; i++) {
			postJson("/api/v1/auth/login", Map.of("email", EMAIL, "password", "intento fallido numero " + i))
					.andExpect(status().isUnauthorized());
		}
		// Incluso con la contrasena correcta, durante el bloqueo se responde lo mismo.
		postJson("/api/v1/auth/login", Map.of("email", EMAIL, "password", PASSWORD))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
		assertThat(jdbc.queryForObject("SELECT locked_until IS NOT NULL FROM users WHERE email = ?",
				Boolean.class, EMAIL)).isTrue();
	}

	@Test
	void laRenovacionEntregaTokensNuevosYReutilizarElViejoCierraTodaLaFamilia() throws Exception {
		register(true);
		String firstRefresh = login(PASSWORD).get("refreshToken").asString();

		String json = postJson("/api/v1/auth/refresh", Map.of("refreshToken", firstRefresh))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		String secondRefresh = jsonMapper.readTree(json).get("refreshToken").asString();
		assertThat(secondRefresh).isNotEqualTo(firstRefresh);

		// Alguien reutiliza el token viejo (posible robo):
		postJson("/api/v1/auth/refresh", Map.of("refreshToken", firstRefresh))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
		// ...y el token nuevo, que era legitimo, tambien queda revocado.
		postJson("/api/v1/auth/refresh", Map.of("refreshToken", secondRefresh))
				.andExpect(status().isUnauthorized());

		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM user_sessions WHERE revoked_reason = 'TOKEN_REUSE'", Integer.class))
				.isEqualTo(1);
	}

	@Test
	void trasCerrarSesionElTokenDeAccesoDejaDeFuncionar() throws Exception {
		register(true);
		String accessToken = login(PASSWORD).get("accessToken").asString();
		me(accessToken).andExpect(status().isOk());

		mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/logout")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isNoContent());

		me(accessToken)
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
	}

	@Test
	void unTokenAlteradoEsRechazado() throws Exception {
		register(true);
		String accessToken = login(PASSWORD).get("accessToken").asString();
		// Se altera un caracter del CONTENIDO (payload): la firma ya no coincide.
		String[] parts = accessToken.split("\\.");
		char[] payload = parts[1].toCharArray();
		payload[10] = payload[10] == 'a' ? 'b' : 'a';
		String tampered = parts[0] + "." + new String(payload) + "." + parts[2];

		me(tampered).andExpect(status().isUnauthorized());
	}

	@Test
	void sinTokenNoSePuedeConsultarMe() throws Exception {
		mockMvc.perform(get("/api/v1/me"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
	}

	@Test
	void laContrasenaNuncaApareceEnLaRespuesta() throws Exception {
		register(true);
		String json = postJson("/api/v1/auth/login", Map.of("email", EMAIL, "password", PASSWORD))
				.andReturn().getResponse().getContentAsString();
		assertThat(json).doesNotContain(PASSWORD).doesNotContain("argon2");
	}

}
