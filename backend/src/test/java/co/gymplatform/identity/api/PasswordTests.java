package co.gymplatform.identity.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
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
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.RecordingEmailSender;
import co.gymplatform.TestcontainersConfiguration;
import co.gymplatform.notifications.application.EmailMessage;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Recuperacion y cambio de contrasena (Tarea 6.7).
 * Sin @Transactional: los correos salen al confirmar la transaccion.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class PasswordTests {

	private static final Pattern CODE = Pattern.compile("usa este:\\s*\\n(\\S+)");
	private static final String EMAIL = "marta.prueba@ejemplo.com";
	private static final String OLD_PASSWORD = "mi contraseña original de pruebas";
	private static final String NEW_PASSWORD = "una contraseña nueva y bastante larga";

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private RecordingEmailSender emails;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		registerActive();
		emails.clear();
	}

	@AfterEach
	void cleanDatabase() {
		jdbc.update("DELETE FROM audit_logs");
		jdbc.update("DELETE FROM user_roles");
		// Avisos y preferencias antes que las cuentas (sus entregas se borran en cascada).
		jdbc.update("DELETE FROM notifications");
		jdbc.update("DELETE FROM notification_preferences");
		jdbc.update("DELETE FROM users");
	}

	private ResultActions postJson(String path, Object body, String bearer) throws Exception {
		var request = MockMvcRequestBuilders.post(path)
				.contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(body));
		if (bearer != null) {
			request.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer);
		}
		return mockMvc.perform(request);
	}

	private void registerActive() throws Exception {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("email", EMAIL);
		body.put("password", OLD_PASSWORD);
		body.put("firstNames", "Marta");
		body.put("lastNames", "Prueba");
		body.put("documentType", "CC");
		body.put("documentNumber", "5000000001");
		body.put("birthDate", LocalDate.now().minusYears(35).toString());
		body.put("alias", "marta_p");
		body.put("acceptedPolicyVersion", "2026-10");
		postJson("/api/v1/auth/register", body, null).andExpect(status().isAccepted());
		jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = now() WHERE email = ?", EMAIL);
	}

	private JsonNode login(String password) throws Exception {
		String json = postJson("/api/v1/auth/login", Map.of("email", EMAIL, "password", password), null)
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json);
	}

	private ResultActions loginAttempt(String password) throws Exception {
		return postJson("/api/v1/auth/login", Map.of("email", EMAIL, "password", password), null);
	}

	private ResultActions me(String accessToken) throws Exception {
		return mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken));
	}

	private String requestResetAndGetToken() throws Exception {
		postJson("/api/v1/auth/password/forgot", Map.of("email", EMAIL), null).andExpect(status().isAccepted());
		List<EmailMessage> received = emails.sentTo(EMAIL);
		assertThat(received).isNotEmpty();
		EmailMessage last = received.getLast();
		assertThat(last.subject()).isEqualTo("Restablece tu contraseña");
		Matcher matcher = CODE.matcher(last.body());
		assertThat(matcher.find()).isTrue();
		return matcher.group(1);
	}

	@Test
	void recuperarContrasenaCambiaLaClaveYCierraTodasLasSesiones() throws Exception {
		String oldAccess = login(OLD_PASSWORD).get("accessToken").asString();
		String token = requestResetAndGetToken();

		postJson("/api/v1/auth/password/reset", Map.of("token", token, "newPassword", NEW_PASSWORD), null)
				.andExpect(status().isOk());

		loginAttempt(OLD_PASSWORD).andExpect(status().isUnauthorized());
		login(NEW_PASSWORD);
		me(oldAccess).andExpect(status().isUnauthorized());
		assertThat(emails.sentTo(EMAIL)).extracting(EmailMessage::subject).contains("Tu contraseña fue cambiada");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'PASSWORD_RESET'",
				Integer.class)).isEqualTo(1);
	}

	@Test
	void pedirRecuperacionDeUnCorreoInexistenteRespondeIgualYNoEnviaNada() throws Exception {
		postJson("/api/v1/auth/password/forgot", Map.of("email", "nadie@ejemplo.com"), null)
				.andExpect(status().isAccepted());
		assertThat(emails.sent()).isEmpty();
	}

	@Test
	void elTokenDeRecuperacionNoSePuedeUsarDosVeces() throws Exception {
		String token = requestResetAndGetToken();
		postJson("/api/v1/auth/password/reset", Map.of("token", token, "newPassword", NEW_PASSWORD), null)
				.andExpect(status().isOk());
		postJson("/api/v1/auth/password/reset", Map.of("token", token, "newPassword", NEW_PASSWORD + " otra"), null)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
	}

	@Test
	void unaContrasenaDebilNoConsumeElToken() throws Exception {
		String token = requestResetAndGetToken();
		postJson("/api/v1/auth/password/reset", Map.of("token", token, "newPassword", "corta"), null)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("PASSWORD_TOO_SHORT"));
		// El mismo token sigue sirviendo para un segundo intento valido.
		postJson("/api/v1/auth/password/reset", Map.of("token", token, "newPassword", NEW_PASSWORD), null)
				.andExpect(status().isOk());
	}

	@Test
	void unTokenDeRecuperacionExpiradoEsRechazado() throws Exception {
		String token = requestResetAndGetToken();
		jdbc.update("UPDATE one_time_tokens SET created_at = now() - interval '2 hours', "
				+ "expires_at = now() - interval '1 hour'");
		postJson("/api/v1/auth/password/reset", Map.of("token", token, "newPassword", NEW_PASSWORD), null)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
	}

	@Test
	void cambiarLaContrasenaExigeLaActualYConservaSoloLaSesionActual() throws Exception {
		JsonNode phone = login(OLD_PASSWORD);
		JsonNode computer = login(OLD_PASSWORD);
		String phoneAccess = phone.get("accessToken").asString();

		postJson("/api/v1/me/password", Map.of("currentPassword", "no es la contraseña", "newPassword", NEW_PASSWORD),
				phoneAccess)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_INCORRECT"));

		postJson("/api/v1/me/password", Map.of("currentPassword", OLD_PASSWORD, "newPassword", NEW_PASSWORD),
				phoneAccess)
				.andExpect(status().isOk());

		me(phoneAccess).andExpect(status().isOk());
		me(computer.get("accessToken").asString()).andExpect(status().isUnauthorized());
		login(NEW_PASSWORD);
		assertThat(emails.sentTo(EMAIL)).extracting(EmailMessage::subject).contains("Tu contraseña fue cambiada");
	}

	@Test
	void laContrasenaNuevaDebeSerDistintaDeLaActual() throws Exception {
		String access = login(OLD_PASSWORD).get("accessToken").asString();
		postJson("/api/v1/me/password", Map.of("currentPassword", OLD_PASSWORD, "newPassword", OLD_PASSWORD), access)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("PASSWORD_UNCHANGED"));
	}

}
