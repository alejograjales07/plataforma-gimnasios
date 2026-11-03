package co.gymplatform.classes.api;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.TestcontainersConfiguration;
import tools.jackson.databind.json.JsonMapper;

/** Franjas de clases personalizadas (Tarea 8B.7, parte 1). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class InstructorSlotTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de franjas";

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Bogota"));
	private static final LocalDate TOMORROW = TODAY.plusDays(1);

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	private MockMvc mockMvc;

	private UUID sedeSur;
	private UUID sedeCentro;
	private String tokenProfe;
	private String tokenOtroProfe;
	private String tokenAna;
	private String tokenBeto;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sedeSur = insertBranch("Sede Sur Franjas", "sur-franjas");
		sedeCentro = insertBranch("Sede Centro Franjas", "centro-franjas");
		UUID gerente = createUser("gerente@ejemplo.com", "9920000001", "gerente_1");
		UUID profe = createUser("profe.uno@ejemplo.com", "9920000002", "profe_uno");
		UUID otro = createUser("profe.dos@ejemplo.com", "9920000003", "profe_dos");
		instructor(profe, "Profe Carla", gerente);
		instructor(otro, "Profe Diego", gerente);
		UUID ana = createUser("ana@ejemplo.com", "9920000004", "ana_1");
		member(ana, gerente);
		createUser("beto@ejemplo.com", "9920000005", "beto_2");
		tokenProfe = login("profe.uno@ejemplo.com");
		tokenOtroProfe = login("profe.dos@ejemplo.com");
		tokenAna = login("ana@ejemplo.com");
		tokenBeto = login("beto@ejemplo.com");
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

	/** Instructor externo aprobado SOLO en Sur. */
	private void instructor(UUID userId, String displayName, UUID approvedBy) {
		jdbc.update("INSERT INTO instructor_profiles (user_id, instructor_type, display_name) VALUES (?, 'EXTERNAL', ?)",
				userId, displayName);
		jdbc.update("""
				INSERT INTO instructor_authorizations (instructor_user_id, branch_id, status, decided_by, decided_at)
				VALUES (?, ?, 'APPROVED', ?, now())""", userId, sedeSur, approvedBy);
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'INSTRUCTOR', ?)", userId, sedeSur);
	}

	private void member(UUID userId, UUID gerente) {
		UUID plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_F', 'Mensual Franjas', 'TIME_BASED', 'MONTHS', 1, 'ALL_BRANCHES', 90000) RETURNING id""",
				UUID.class);
		jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", userId, gerente, sedeSur);
		jdbc.update("""
				INSERT INTO memberships (user_id, plan_id, sold_at_branch_id, plan_name_snapshot, price_cop_snapshot,
				                         plan_snapshot, start_date, end_date, origin, registered_by)
				VALUES (?, ?, ?, 'Mensual', 90000, '{"branchAccess": "ALL_BRANCHES"}'::jsonb, ?, ?, 'RECEPTION', ?)""",
				userId, plan, sedeSur, TODAY, TODAY.plusDays(29), gerente);
	}

	private String login(String email) throws Exception {
		String json = send(post("/api/v1/auth/login"), Map.of("email", email, "password", PASSWORD), null)
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("accessToken").asString();
	}

	private UUID insertBranch(String name, String slug) {
		return jdbc.queryForObject("INSERT INTO branches (name, slug, status) VALUES (?, ?, 'ACTIVE') RETURNING id",
				UUID.class, name, slug);
	}

	private Map<String, Object> slot(UUID branch, LocalDate date, String time, int minutes) {
		Map<String, Object> body = new HashMap<>();
		body.put("branchId", branch);
		body.put("date", date.toString());
		body.put("startTime", time);
		body.put("durationMinutes", minutes);
		body.put("priceCop", 50000);
		body.put("notes", "Traer toalla");
		return body;
	}

	private ResultActions publish(Map<String, Object> body, String bearer) throws Exception {
		return send(post("/api/v1/me/instructor-slots"), body, bearer);
	}

	private UUID idOf(ResultActions result) throws Exception {
		return UUID.fromString(jsonMapper.readTree(result.andReturn().getResponse().getContentAsString()).get("id")
				.asString());
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void unInstructorPublicaUnaFranjaYLosMiembrosLaVenConLaTarifaYElAvisoDePago() throws Exception {
		publish(slot(sedeSur, TOMORROW, "08:00", 60), tokenProfe)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("OPEN"))
				.andExpect(jsonPath("$.date").value(TOMORROW.toString()))
				.andExpect(jsonPath("$.startTime").value("08:00"))
				.andExpect(jsonPath("$.durationMinutes").value(60))
				.andExpect(jsonPath("$.priceCop").value(50000))
				.andExpect(jsonPath("$.branchName").value("Sede Sur Franjas"));

		send(get("/api/v1/instructors/profe_uno/slots"), null, tokenAna)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.displayName").value("Profe Carla"))
				.andExpect(jsonPath("$.typeLabel").value("Instructor externo"))
				.andExpect(jsonPath("$.paymentNotice").value("El pago se acuerda directamente con el instructor."))
				.andExpect(jsonPath("$.slots.length()").value(1))
				.andExpect(jsonPath("$.slots[0].priceCop").value(50000))
				.andExpect(jsonPath("$.slots[0].notes").value("Traer toalla"))
				.andExpect(jsonPath("$.instructorUserId").doesNotExist());
		send(get("/api/v1/instructors/profe_uno/slots?branchId=" + sedeCentro), null, tokenAna)
				.andExpect(jsonPath("$.slots.length()").value(0));
	}

	@Test
	void soloSePublicaEnSedesDondeElInstructorEstaAprobado() throws Exception {
		publish(slot(sedeCentro, TOMORROW, "08:00", 60), tokenProfe).andExpect(status().isForbidden());
		publish(slot(sedeSur, TOMORROW, "08:00", 60), tokenAna).andExpect(status().isForbidden());
	}

	@Test
	void lasFranjasDeUnInstructorNoSeCruzan() throws Exception {
		UUID primera = idOf(publish(slot(sedeSur, TOMORROW, "08:00", 60), tokenProfe).andExpect(status().isCreated()));
		publish(slot(sedeSur, TOMORROW, "08:30", 60), tokenProfe)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("SLOT_OVERLAP"));
		// Justo cuando termina la anterior: permitido.
		publish(slot(sedeSur, TOMORROW, "09:00", 60), tokenProfe).andExpect(status().isCreated());
		// Otro instructor a la misma hora: permitido.
		publish(slot(sedeSur, TOMORROW, "08:00", 60), tokenOtroProfe).andExpect(status().isCreated());
		// Una franja cancelada deja libre su horario.
		send(post("/api/v1/me/instructor-slots/" + primera + "/cancel"), null, tokenProfe).andExpect(status().isOk());
		publish(slot(sedeSur, TOMORROW, "08:30", 30), tokenProfe).andExpect(status().isCreated());
	}

	@Test
	void lasFechasLaDuracionYLaTarifaSeValidan() throws Exception {
		publish(slot(sedeSur, TODAY.minusDays(1), "08:00", 60), tokenProfe)
				.andExpect(jsonPath("$.code").value("SLOT_IN_PAST"));
		publish(slot(sedeSur, TODAY.plusDays(62), "08:00", 60), tokenProfe)
				.andExpect(jsonPath("$.code").value("SLOT_TOO_FAR"));
		publish(slot(sedeSur, TOMORROW, "08:00", 300), tokenProfe)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		Map<String, Object> negativa = slot(sedeSur, TOMORROW, "08:00", 60);
		negativa.put("priceCop", -1);
		publish(negativa, tokenProfe).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
	}

	@Test
	void cadaInstructorCancelaSoloSusFranjasLibres() throws Exception {
		UUID franja = idOf(publish(slot(sedeSur, TOMORROW, "10:00", 60), tokenProfe).andExpect(status().isCreated()));

		send(post("/api/v1/me/instructor-slots/" + franja + "/cancel"), null, tokenOtroProfe)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("SLOT_NOT_FOUND"));
		send(post("/api/v1/me/instructor-slots/" + franja + "/cancel"), Map.of("reason", "Viaje"), tokenProfe)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CANCELLED"))
				.andExpect(jsonPath("$.cancellationReason").value("Viaje"));
		send(post("/api/v1/me/instructor-slots/" + franja + "/cancel"), null, tokenProfe)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("SLOT_NOT_OPEN"));

		send(get("/api/v1/me/instructor-slots"), null, tokenProfe)
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].status").value("CANCELLED"));
		send(get("/api/v1/instructors/profe_uno/slots"), null, tokenAna).andExpect(jsonPath("$.slots.length()").value(0));
	}

	@Test
	void verFranjasExigeMembresiaYUnInstructorAprobado() throws Exception {
		send(get("/api/v1/instructors/profe_uno/slots"), null, tokenBeto)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("MEMBERSHIP_REQUIRED"));
		// beto_2 existe pero no es instructor; nadie_9 no existe: misma respuesta.
		send(get("/api/v1/instructors/beto_2/slots"), null, tokenAna)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("INSTRUCTOR_NOT_FOUND"));
		send(get("/api/v1/instructors/nadie_9/slots"), null, tokenAna)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("INSTRUCTOR_NOT_FOUND"));
	}

}
