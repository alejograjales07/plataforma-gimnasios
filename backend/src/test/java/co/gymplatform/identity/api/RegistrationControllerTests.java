package co.gymplatform.identity.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.TestcontainersConfiguration;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pruebas del registro (Tarea 6.3) contra PostgreSQL real.
 * Cada prueba se deshace al terminar (@Transactional).
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class RegistrationControllerTests {

	private static final String VALID_PASSWORD = "mi rutina de los lunes y jueves";
	private static final String NEUTRAL = "Si los datos son válidos, recibirás un correo para activar tu cuenta.";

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

	private Map<String, Object> validRequest() {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("email", "Ana.Prueba@Ejemplo.com");
		body.put("password", VALID_PASSWORD);
		body.put("firstNames", "Ana María");
		body.put("lastNames", "Prueba Ficticia");
		body.put("documentType", "CC");
		body.put("documentNumber", "1000000001");
		body.put("birthDate", LocalDate.now().minusYears(25).toString());
		body.put("phone", "+573001234567");
		body.put("alias", "ana_prueba");
		body.put("acceptedPolicyVersion", "2026-10");
		return body;
	}

	private ResultActions register(Map<String, Object> body) throws Exception {
		return mockMvc.perform(post("/api/v1/auth/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(body)));
	}

	private int count(String sql, Object... args) {
		Integer value = jdbc.queryForObject(sql, Integer.class, args);
		return value == null ? 0 : value;
	}

	@Test
	void registroValidoCreaTodoYGuardaLaContrasenaConArgon2id() throws Exception {
		register(validRequest())
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.message").value(NEUTRAL));

		Map<String, Object> user = jdbc.queryForMap(
				"SELECT id, email, password_hash, status FROM users WHERE email = ?", "ana.prueba@ejemplo.com");
		assertThat(user.get("status")).isEqualTo("PENDING_VERIFICATION");
		String hash = (String) user.get("password_hash");
		assertThat(hash).startsWith("{argon2}$argon2id$").doesNotContain(VALID_PASSWORD);

		Object userId = user.get("id");
		assertThat(count("SELECT count(*) FROM user_private_data WHERE user_id = ? AND document_number = '1000000001'", userId)).isEqualTo(1);
		assertThat(count("SELECT count(*) FROM profiles WHERE user_id = ? AND alias = 'ana_prueba'", userId)).isEqualTo(1);
		assertThat(count("SELECT count(*) FROM user_roles WHERE user_id = ? AND role_code = 'MEMBER' AND revoked_at IS NULL", userId)).isEqualTo(1);
		assertThat(count("SELECT count(*) FROM data_policy_acceptances WHERE user_id = ? AND policy_version = '2026-10'", userId)).isEqualTo(1);
		assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'USER_REGISTERED' AND entity_id = ?", userId)).isEqualTo(1);
	}

	@Test
	void correoRepetidoRespondeIgualPeroNoCreaOtraCuenta() throws Exception {
		register(validRequest()).andExpect(status().isAccepted());

		Map<String, Object> second = validRequest();
		second.put("email", "ANA.PRUEBA@ejemplo.com"); // mismo correo, otras mayusculas
		second.put("documentNumber", "1000000002");
		second.put("alias", "otra_ana");
		register(second)
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.message").value(NEUTRAL));

		assertThat(count("SELECT count(*) FROM users")).isEqualTo(1);
	}

	@Test
	void documentoRepetidoRespondeIgualPeroNoCreaOtraCuenta() throws Exception {
		register(validRequest()).andExpect(status().isAccepted());

		Map<String, Object> second = validRequest();
		second.put("email", "otra@ejemplo.com");
		second.put("alias", "otra_ana");
		register(second).andExpect(status().isAccepted());

		assertThat(count("SELECT count(*) FROM users")).isEqualTo(1);
	}

	@Test
	void aliasRepetidoResponde409() throws Exception {
		register(validRequest()).andExpect(status().isAccepted());

		Map<String, Object> second = validRequest();
		second.put("email", "otra@ejemplo.com");
		second.put("documentNumber", "1000000002");
		second.put("alias", "ANA_PRUEBA");
		register(second)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ALIAS_TAKEN"));
	}

	@Test
	void menorDeEdadEsRechazado() throws Exception {
		Map<String, Object> body = validRequest();
		body.put("birthDate", LocalDate.now().minusYears(17).toString());
		register(body)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("UNDERAGE"));
		assertThat(count("SELECT count(*) FROM users")).isZero();
	}

	@Test
	void contrasenaCortaEsRechazada() throws Exception {
		Map<String, Object> body = validRequest();
		body.put("password", "corta123");
		register(body)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("PASSWORD_TOO_SHORT"));
	}

	@Test
	void contrasenaFiltradaEsRechazada() throws Exception {
		Map<String, Object> body = validRequest();
		body.put("password", TestcontainersConfiguration.KNOWN_BREACHED_PASSWORD);
		register(body)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("PASSWORD_BREACHED"));
	}

	@Test
	void contrasenaConElAliasEsRechazada() throws Exception {
		Map<String, Object> body = validRequest();
		body.put("password", "ana_prueba es mi clave segura");
		register(body)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("PASSWORD_CONTAINS_PERSONAL_DATA"));
	}

	@Test
	void aliasReservadoEsRechazado() throws Exception {
		Map<String, Object> body = validRequest();
		body.put("alias", "Admin");
		register(body)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("ALIAS_NOT_ALLOWED"));
	}

	@Test
	void versionDePoliticaDesactualizadaEsRechazada() throws Exception {
		Map<String, Object> body = validRequest();
		body.put("acceptedPolicyVersion", "2020-01");
		register(body)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("POLICY_VERSION_OUTDATED"));
	}

	@Test
	void datosConFormatoInvalidoListanLosCamposSinRepetirLosValores() throws Exception {
		Map<String, Object> body = validRequest();
		body.put("email", "esto-no-es-un-correo");
		body.put("alias", "x");
		body.put("password", null);
		register(body)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
				.andExpect(jsonPath("$.errors.length()").value(3))
				.andExpect(jsonPath("$.errors[*].field").isArray());
	}

	@Test
	void elRegistroEsPublicoPeroOtrosEndpointsDeAuthNo() throws Exception {
		mockMvc.perform(post("/api/v1/auth/otra-cosa").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isUnauthorized());
	}

}
