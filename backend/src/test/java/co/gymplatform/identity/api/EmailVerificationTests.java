package co.gymplatform.identity.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.RecordingEmailSender;
import co.gymplatform.TestcontainersConfiguration;
import co.gymplatform.notifications.application.EmailMessage;
import tools.jackson.databind.json.JsonMapper;

/**
 * Verificacion de correo (Tarea 6.4).
 *
 * Estas pruebas NO usan @Transactional: los correos se envian solo cuando la
 * transaccion se confirma (AFTER_COMMIT), y una prueba transaccional nunca
 * confirma. Por eso se limpian las tablas manualmente despues de cada prueba.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class EmailVerificationTests {

	private static final Pattern CODE = Pattern.compile("usa este:\\s*\\n(\\S+)");
	private static final String EMAIL = "lucia.prueba@ejemplo.com";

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
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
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

	private ResultActions post(String path, Map<String, Object> body) throws Exception {
		return mockMvc.perform(
				org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path)
						.contentType(MediaType.APPLICATION_JSON)
						.content(jsonMapper.writeValueAsString(body)));
	}

	private Map<String, Object> registration(String email, String document, String alias) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("email", email);
		body.put("password", "una frase larga para la prueba de correo");
		body.put("firstNames", "Lucía");
		body.put("lastNames", "Prueba");
		body.put("documentType", "CC");
		body.put("documentNumber", document);
		body.put("birthDate", LocalDate.now().minusYears(30).toString());
		body.put("alias", alias);
		body.put("acceptedPolicyVersion", "2026-10");
		return body;
	}

	private static String tokenFrom(EmailMessage message) {
		Matcher matcher = CODE.matcher(message.body());
		assertThat(matcher.find()).as("el correo debe incluir el código").isTrue();
		return matcher.group(1);
	}

	private String userStatus(String email) {
		return jdbc.queryForObject("SELECT status FROM users WHERE email = ?", String.class, email);
	}

	@Test
	void alRegistrarseLlegaUnCorreoYElTokenActivaLaCuenta() throws Exception {
		post("/api/v1/auth/register", registration(EMAIL, "2000000001", "lucia_p")).andExpect(status().isAccepted());

		List<EmailMessage> received = emails.sentTo(EMAIL);
		assertThat(received).hasSize(1);
		assertThat(received.getFirst().subject()).isEqualTo("Activa tu cuenta");
		assertThat(userStatus(EMAIL)).isEqualTo("PENDING_VERIFICATION");

		post("/api/v1/auth/verify-email", Map.of("token", tokenFrom(received.getFirst())))
				.andExpect(status().isOk());

		assertThat(userStatus(EMAIL)).isEqualTo("ACTIVE");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'EMAIL_VERIFIED'",
				Integer.class)).isEqualTo(1);
	}

	@Test
	void elTokenNoSePuedeUsarDosVeces() throws Exception {
		post("/api/v1/auth/register", registration(EMAIL, "2000000001", "lucia_p")).andExpect(status().isAccepted());
		String token = tokenFrom(emails.sentTo(EMAIL).getFirst());

		post("/api/v1/auth/verify-email", Map.of("token", token)).andExpect(status().isOk());
		post("/api/v1/auth/verify-email", Map.of("token", token))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
	}

	@Test
	void unTokenInventadoEsRechazado() throws Exception {
		post("/api/v1/auth/verify-email", Map.of("token", "token-que-no-existe"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
	}

	@Test
	void unTokenExpiradoEsRechazado() throws Exception {
		post("/api/v1/auth/register", registration(EMAIL, "2000000001", "lucia_p")).andExpect(status().isAccepted());
		String token = tokenFrom(emails.sentTo(EMAIL).getFirst());
		jdbc.update("UPDATE one_time_tokens SET created_at = now() - interval '2 days', "
				+ "expires_at = now() - interval '1 day'");

		post("/api/v1/auth/verify-email", Map.of("token", token))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
		assertThat(userStatus(EMAIL)).isEqualTo("PENDING_VERIFICATION");
	}

	@Test
	void elReenvioAnulaElTokenAnteriorYEnviaUnoNuevo() throws Exception {
		post("/api/v1/auth/register", registration(EMAIL, "2000000001", "lucia_p")).andExpect(status().isAccepted());
		String firstToken = tokenFrom(emails.sentTo(EMAIL).getFirst());

		post("/api/v1/auth/resend-verification", Map.of("email", "LUCIA.PRUEBA@ejemplo.com"))
				.andExpect(status().isAccepted());
		List<EmailMessage> received = emails.sentTo(EMAIL);
		assertThat(received).hasSize(2);
		String secondToken = tokenFrom(received.get(1));
		assertThat(secondToken).isNotEqualTo(firstToken);

		post("/api/v1/auth/verify-email", Map.of("token", firstToken)).andExpect(status().isBadRequest());
		post("/api/v1/auth/verify-email", Map.of("token", secondToken)).andExpect(status().isOk());
	}

	@Test
	void elReenvioAUnCorreoInexistenteRespondeIgualYNoEnviaNada() throws Exception {
		post("/api/v1/auth/resend-verification", Map.of("email", "nadie@ejemplo.com"))
				.andExpect(status().isAccepted());
		assertThat(emails.sent()).isEmpty();
	}

	@Test
	void unRegistroDuplicadoAvisaAlTitularYNoEnviaVerificacion() throws Exception {
		post("/api/v1/auth/register", registration(EMAIL, "2000000001", "lucia_p")).andExpect(status().isAccepted());
		emails.clear();

		// Mismo documento, otro correo: el aviso va al TITULAR, no a quien lo intenta.
		post("/api/v1/auth/register", registration("intruso@ejemplo.com", "2000000001", "otro_alias"))
				.andExpect(status().isAccepted());

		assertThat(emails.sentTo("intruso@ejemplo.com")).isEmpty();
		List<EmailMessage> notices = emails.sentTo(EMAIL);
		assertThat(notices).hasSize(1);
		assertThat(notices.getFirst().subject()).isEqualTo("Intento de registro con tus datos");
	}

}
