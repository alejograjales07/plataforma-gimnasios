package co.gymplatform.gymmanagement.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.TestcontainersConfiguration;
import co.gymplatform.classes.application.ClassRules;
import tools.jackson.databind.json.JsonMapper;

/** Configuracion del gimnasio editable desde el panel (Tarea 9.3). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class GymSettingsAdminTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de configuracion";

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private ClassRules classRules;

	private MockMvc mockMvc;

	private String tokenGerente;
	private String tokenJefeSur;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		UUID sedeSur = jdbc.queryForObject(
				"INSERT INTO branches (name, slug, status) VALUES ('Sede Sur Ajustes', 'sur-ajustes', 'ACTIVE') RETURNING id",
				UUID.class);
		UUID gerente = createUser("gerente@ejemplo.com", "9950000001", "gerente_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code) VALUES (?, 'GYM_ADMIN')", gerente);
		UUID jefeSur = createUser("jefatura@ejemplo.com", "9950000002", "jefatura_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'BRANCH_ADMIN', ?)", jefeSur,
				sedeSur);
		tokenGerente = login("gerente@ejemplo.com");
		tokenJefeSur = login("jefatura@ejemplo.com");
	}

	// ---------------------------------------------------------------- ayudas

	private ResultActions send(MockHttpServletRequestBuilder request, Object body, String bearer) throws Exception {
		if (body != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(jsonMapper.writeValueAsString(body));
		}
		if (bearer != null) {
			request.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer);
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
		send(post("/api/v1/auth/register"), body, null).andExpect(status().isAccepted());
		jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = now() WHERE email = ?", email);
		return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
	}

	private String login(String email) throws Exception {
		String json = send(post("/api/v1/auth/login"), Map.of("email", email, "password", PASSWORD), null)
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("accessToken").asString();
	}

	private Map<String, Object> rules(int bookingWindow, int maxActive) {
		Map<String, Object> rules = new LinkedHashMap<>();
		rules.put("classBookingWindowDays", bookingWindow);
		rules.put("classCancelBeforeHours", 3);
		rules.put("maxActiveReservations", maxActive);
		rules.put("classSessionsAheadWeeks", 3);
		rules.put("personalCancelBeforeHours", 24);
		rules.put("instructorSlotsAheadDays", 90);
		rules.put("ratingWindowDays", 15);
		rules.put("expiringSoonDays", 5);
		rules.put("membershipReminderFirstDays", 5);
		rules.put("membershipReminderSecondDays", 2);
		rules.put("classReminderHours", 1);
		rules.put("notificationRetentionDays", 60);
		rules.put("communityRequiresActiveMembership", true);
		return rules;
	}

	private Map<String, Object> settings(String timezone, Map<String, Object> rules) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("name", "  Gimnasio Ejemplo ");
		body.put("legalName", "Gimnasio Ejemplo S.A.S.");
		body.put("taxId", "900000000-1");
		body.put("timezone", timezone);
		body.put("contactEmail", "contacto@ejemplo.com");
		body.put("contactPhone", "6060000000");
		body.put("graceDays", 2);
		body.put("rules", rules);
		return body;
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void elAdministradorGeneralConsultaYCambiaLaConfiguracion() throws Exception {
		send(get("/api/v1/admin/gym-settings"), null, tokenGerente)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.rules.classBookingWindowDays").value(7))
				.andExpect(jsonPath("$.rules.expiringSoonDays").value(7))
				.andExpect(jsonPath("$.rules.membershipReminderFirstDays").value(3))
				.andExpect(jsonPath("$.rules.notificationRetentionDays").value(90))
				.andExpect(jsonPath("$.rules.communityRequiresActiveMembership").value(false));

		send(put("/api/v1/admin/gym-settings"), settings("America/Bogota", rules(3, 1)), tokenGerente)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.configured").value(true))
				.andExpect(jsonPath("$.name").value("Gimnasio Ejemplo"))
				.andExpect(jsonPath("$.graceDays").value(2))
				.andExpect(jsonPath("$.rules.classBookingWindowDays").value(3))
				.andExpect(jsonPath("$.rules.maxActiveReservations").value(1));

		send(get("/api/v1/admin/gym-settings"), null, tokenGerente)
				.andExpect(jsonPath("$.taxId").value("900000000-1"))
				.andExpect(jsonPath("$.rules.expiringSoonDays").value(5))
				.andExpect(jsonPath("$.rules.membershipReminderFirstDays").value(5))
				.andExpect(jsonPath("$.rules.membershipReminderSecondDays").value(2))
				.andExpect(jsonPath("$.rules.classReminderHours").value(1))
				.andExpect(jsonPath("$.rules.notificationRetentionDays").value(60))
				.andExpect(jsonPath("$.rules.communityRequiresActiveMembership").value(true));
		assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'GYM_SETTINGS_UPDATED'",
				Integer.class)).isEqualTo(1);
	}

	@Test
	void lasClasesUsanLasReglasNuevasDeInmediato() throws Exception {
		assertThat(classRules.bookingWindowDays()).isEqualTo(7);

		send(put("/api/v1/admin/gym-settings"), settings("America/Bogota", rules(3, 1)), tokenGerente)
				.andExpect(status().isOk());

		assertThat(classRules.bookingWindowDays()).isEqualTo(3);
		assertThat(classRules.maxActiveReservations()).isEqualTo(1);
		assertThat(classRules.cancelBeforeHours()).isEqualTo(3);
		assertThat(classRules.sessionsAheadWeeks()).isEqualTo(3);
		assertThat(classRules.personalCancelBeforeHours()).isEqualTo(24);
		assertThat(classRules.slotsAheadDays()).isEqualTo(90);
		assertThat(classRules.ratingWindowDays()).isEqualTo(15);
	}

	@Test
	void soloElAdministradorGeneralCambiaLaConfiguracion() throws Exception {
		send(get("/api/v1/admin/gym-settings"), null, tokenJefeSur).andExpect(status().isForbidden());
		send(put("/api/v1/admin/gym-settings"), settings("America/Bogota", rules(3, 1)), tokenJefeSur)
				.andExpect(status().isForbidden());
		send(get("/api/v1/admin/gym-settings"), null, null).andExpect(status().isUnauthorized());
	}

	@Test
	void losDatosYLasReglasSeValidan() throws Exception {
		send(put("/api/v1/admin/gym-settings"), settings("America/Ciudad_Inventada", rules(3, 1)), tokenGerente)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("TIMEZONE_INVALID"));
		send(put("/api/v1/admin/gym-settings"), settings("America/Bogota", rules(0, 1)), tokenGerente)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		send(put("/api/v1/admin/gym-settings"), settings("America/Bogota", rules(3, 21)), tokenGerente)
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		Map<String, Object> correoMalo = settings("America/Bogota", rules(3, 1));
		correoMalo.put("contactEmail", "no-es-correo");
		send(put("/api/v1/admin/gym-settings"), correoMalo, tokenGerente)
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		Map<String, Object> sinReglas = settings("America/Bogota", rules(3, 1));
		sinReglas.remove("rules");
		send(put("/api/v1/admin/gym-settings"), sinReglas, tokenGerente)
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

		// El segundo aviso de vencimiento debe ir despues del primero.
		Map<String, Object> avisosAlReves = rules(3, 1);
		avisosAlReves.put("membershipReminderFirstDays", 2);
		avisosAlReves.put("membershipReminderSecondDays", 2);
		send(put("/api/v1/admin/gym-settings"), settings("America/Bogota", avisosAlReves), tokenGerente)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("REMINDER_ORDER_INVALID"));
		Map<String, Object> conservacionCorta = rules(3, 1);
		conservacionCorta.put("notificationRetentionDays", 10);
		send(put("/api/v1/admin/gym-settings"), settings("America/Bogota", conservacionCorta), tokenGerente)
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
	}

}
