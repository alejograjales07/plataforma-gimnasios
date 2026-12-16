package co.gymplatform.shared.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.RecordingEmailSender;
import co.gymplatform.TestcontainersConfiguration;
import co.gymplatform.memberships.application.MemberLinkService;
import co.gymplatform.shared.error.ApiException;
import co.gymplatform.shared.error.TooManyRequestsException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Limite de solicitudes de extremo a extremo (Tarea 6.9).
 * Aqui SI se activa el limitador. Cada prueba usa una IP distinta porque
 * el contador vive durante todo el contexto de pruebas.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@TestPropertySource(properties = "gym.security.rate-limit.enabled=true")
class RateLimitTests {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private RecordingEmailSender emails;

	@Autowired
	private MemberLinkService memberLinkService;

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
		// Confirmaciones de pago rechazadas (se guardan aunque la respuesta sea 400).
		jdbc.update("DELETE FROM payment_notifications");
		jdbc.update("DELETE FROM users");
		jdbc.update("DELETE FROM branches WHERE slug = 'sede-limite'");
	}

	private ResultActions postFrom(String ip, String path, Object body) throws Exception {
		return mockMvc.perform(MockMvcRequestBuilders.post(path)
				.contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(body))
				.with(request -> {
					request.setRemoteAddr(ip);
					return request;
				}));
	}

	@Test
	void trasVeinteIntentosDeLoginDesdeLaMismaIpResponde429() throws Exception {
		Map<String, String> login = Map.of("email", "nadie@ejemplo.com", "password", "una contraseña cualquiera");
		for (int i = 0; i < 20; i++) {
			postFrom("10.1.0.1", "/api/v1/auth/login", login).andExpect(status().isUnauthorized());
		}
		postFrom("10.1.0.1", "/api/v1/auth/login", login)
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("RATE_LIMITED"))
				.andExpect(header().exists("Retry-After"));
	}

	@Test
	void otraIpNoSeVeAfectada() throws Exception {
		Map<String, String> login = Map.of("email", "nadie@ejemplo.com", "password", "una contraseña cualquiera");
		for (int i = 0; i < 21; i++) {
			postFrom("10.2.0.1", "/api/v1/auth/login", login);
		}
		postFrom("10.2.0.2", "/api/v1/auth/login", login).andExpect(status().isUnauthorized());
	}

	@Test
	void nadiePuedeInundarLaPaginaDeConfirmacionDePagos() throws Exception {
		// Sin firma: cada una se rechaza (400) y se anota en la base.
		for (int i = 0; i < 120; i++) {
			postFrom("10.5.0.1", "/api/v1/payments/webhooks/payu", Map.of("value", "1"))
					.andExpect(status().isBadRequest());
		}
		postFrom("10.5.0.1", "/api/v1/payments/webhooks/payu", Map.of("value", "1"))
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("RATE_LIMITED"));
		assertThat(jdbc.queryForObject("SELECT count(*) FROM payment_notifications", Integer.class))
				.isEqualTo(120);
	}

	@Test
	void losEndpointsPublicosDeConsultaNoSeLimitan() throws Exception {
		for (int i = 0; i < 50; i++) {
			mockMvc.perform(get("/api/v1/branches")).andExpect(status().isOk());
		}
	}

	@Test
	void nadiePuedeInundarElCorreoDeOtraPersona() throws Exception {
		jdbc.update("INSERT INTO users (email, password_hash, status) VALUES ('victima@ejemplo.com', '{argon2}x', 'ACTIVE')");

		// 5 solicitudes desde IPs distintas (para no chocar con el limite por IP):
		for (int i = 1; i <= 5; i++) {
			postFrom("10.3.0." + i, "/api/v1/auth/password/forgot", Map.of("email", "victima@ejemplo.com"))
					.andExpect(status().isAccepted());
		}

		// Todas reciben la misma respuesta, pero solo salen 3 correos por hora.
		assertThat(emails.sentTo("victima@ejemplo.com")).hasSize(3);
	}

	@Test
	void recepcionTieneUnLimiteDeBusquedasPorHora() {
		UUID sede = jdbc.queryForObject(
				"INSERT INTO branches (name, slug, status) VALUES ('Sede Limite', 'sede-limite', 'ACTIVE') RETURNING id",
				UUID.class);
		UUID empleado = jdbc.queryForObject(
				"INSERT INTO users (email, password_hash, status) VALUES ('limite@ejemplo.com', 'x', 'ACTIVE') RETURNING id",
				UUID.class);
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'RECEPTIONIST', ?)", empleado,
				sede);

		// Las primeras 120 busquedas se atienden (aqui: "no encontrada").
		for (int i = 0; i < 120; i++) {
			String correo = "nadie" + i + "@ejemplo.com";
			assertThatThrownBy(() -> memberLinkService.lookup(empleado, sede, correo))
					.isInstanceOf(ApiException.class)
					.hasFieldOrPropertyWithValue("code", "MEMBER_NOT_FOUND");
		}
		// La 121 ya no.
		assertThatThrownBy(() -> memberLinkService.lookup(empleado, sede, "otro@ejemplo.com"))
				.isInstanceOf(TooManyRequestsException.class)
				.hasFieldOrPropertyWithValue("code", "RATE_LIMITED");
	}

}
