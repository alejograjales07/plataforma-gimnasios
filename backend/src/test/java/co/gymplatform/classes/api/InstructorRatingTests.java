package co.gymplatform.classes.api;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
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

/** Calificaciones de instructores con mancuernas (Tarea 8B.8). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class InstructorRatingTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de mancuernas";

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Bogota"));
	private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MINUTES);

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	private MockMvc mockMvc;

	private UUID sedeSur;
	private UUID gerente;
	private UUID plan;
	private UUID profe;
	private UUID ana;
	private UUID eva;
	private UUID fer;
	private int horas;
	private String tokenProfe;
	private String tokenAna;
	private String tokenEva;
	private String tokenFer;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sedeSur = jdbc.queryForObject(
				"INSERT INTO branches (name, slug, status) VALUES ('Sede Sur Mancuernas', 'sur-mancuernas', 'ACTIVE') RETURNING id",
				UUID.class);
		gerente = createUser("gerente@ejemplo.com", "9940000001", "gerente_1");
		plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_M', 'Mensual Mancuernas', 'TIME_BASED', 'MONTHS', 1, 'ALL_BRANCHES', 90000) RETURNING id""",
				UUID.class);
		profe = createUser("profe.uno@ejemplo.com", "9940000002", "profe_uno");
		jdbc.update("INSERT INTO instructor_profiles (user_id, instructor_type, display_name) VALUES (?, 'EXTERNAL', 'Profe Carla')",
				profe);
		jdbc.update("""
				INSERT INTO instructor_authorizations (instructor_user_id, branch_id, status, decided_by, decided_at)
				VALUES (?, ?, 'APPROVED', ?, now())""", profe, sedeSur, gerente);
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'INSTRUCTOR', ?)", profe, sedeSur);
		ana = createUser("ana@ejemplo.com", "9940000003", "ana_1");
		eva = createUser("eva@ejemplo.com", "9940000004", "eva_5");
		fer = createUser("fer@ejemplo.com", "9940000005", "fer_6");
		for (UUID persona : new UUID[] { ana, eva, fer }) {
			member(persona);
		}
		tokenProfe = login("profe.uno@ejemplo.com");
		tokenAna = login("ana@ejemplo.com");
		tokenEva = login("eva@ejemplo.com");
		tokenFer = login("fer@ejemplo.com");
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

	private void member(UUID userId) {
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

	/** Clase de 1 hora con la Profe Carla, que termino hace {@code endedAgo}, con el estado indicado. */
	private UUID booking(UUID member, Duration endedAgo, String status) {
		Instant endsAt = NOW.minus(endedAgo).minus(Duration.ofHours(++horas * 2L)); // horarios que no se cruzan
		UUID slot = jdbc.queryForObject("""
				INSERT INTO instructor_slots (instructor_user_id, branch_id, starts_at, ends_at, price_cop, status)
				VALUES (?, ?, ?, ?, 50000, 'BOOKED') RETURNING id""", UUID.class, profe, sedeSur,
				Timestamp.from(endsAt.minus(Duration.ofHours(1))), Timestamp.from(endsAt));
		boolean done = status.equals("COMPLETED") || status.equals("NO_SHOW");
		return jdbc.queryForObject("""
				INSERT INTO personal_bookings (slot_id, member_id, instructor_user_id, price_cop_snapshot, status,
				                               confirmed_at, outcome_at)
				VALUES (?, ?, ?, 50000, ?, now(), ?) RETURNING id""", UUID.class, slot, member, profe, status,
				done ? Timestamp.from(endsAt) : null);
	}

	private ResultActions rate(UUID bookingId, Object score, String bearer) throws Exception {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("score", score);
		return send(post("/api/v1/me/personal-bookings/" + bookingId + "/rating"), body, bearer);
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void elMiembroCalificaUnaClaseRealizadaUnaSolaVez() throws Exception {
		UUID clase = booking(ana, Duration.ofHours(1), "COMPLETED");
		send(get("/api/v1/me/personal-bookings"), null, tokenAna)
				.andExpect(jsonPath("$[0].canRate").value(true))
				.andExpect(jsonPath("$[0].myRating").isEmpty());

		rate(clase, 5, tokenAna)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.score").value(5));
		rate(clase, 2, tokenAna)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ALREADY_RATED"));

		send(get("/api/v1/me/personal-bookings"), null, tokenAna)
				.andExpect(jsonPath("$[0].myRating").value(5))
				.andExpect(jsonPath("$[0].canRate").value(false));
		// Calificada: el instructor ya no puede cambiar el resultado.
		send(post("/api/v1/me/instructor-bookings/" + clase + "/outcome"), Map.of("outcome", "NO_SHOW"), tokenProfe)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("BOOKING_ALREADY_RATED"));
	}

	@Test
	void soloCalificaQuienTomoLaClaseYSoloSiSeRealizo() throws Exception {
		UUID deAna = booking(ana, Duration.ofHours(1), "COMPLETED");

		rate(deAna, 4, tokenEva)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("BOOKING_NOT_FOUND"));
		rate(booking(ana, Duration.ofHours(1), "NO_SHOW"), 1, tokenAna)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("BOOKING_NOT_COMPLETED"));
		rate(booking(ana, Duration.ofHours(1), "CONFIRMED"), 3, tokenAna)
				.andExpect(jsonPath("$.code").value("BOOKING_NOT_COMPLETED"));
		rate(deAna, 6, tokenAna)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		rate(deAna, 0, tokenAna).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		rate(deAna, null, tokenAna).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
	}

	@Test
	void unaClaseSeCalificaHastaTreintaDiasDespues() throws Exception {
		rate(booking(ana, Duration.ofDays(31), "COMPLETED"), 5, tokenAna)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("RATING_WINDOW_CLOSED"));
		rate(booking(ana, Duration.ofDays(29), "COMPLETED"), 5, tokenAna).andExpect(status().isCreated());
	}

	@Test
	void elPromedioSoloApareceConAlMenosTresCalificaciones() throws Exception {
		rate(booking(ana, Duration.ofHours(1), "COMPLETED"), 5, tokenAna).andExpect(status().isCreated());
		rate(booking(eva, Duration.ofHours(1), "COMPLETED"), 4, tokenEva).andExpect(status().isCreated());

		send(get("/api/v1/instructors?branchId=" + sedeSur), null, tokenAna)
				.andExpect(jsonPath("$[0].displayName").value("Profe Carla"))
				.andExpect(jsonPath("$[0].rating").isEmpty());
		send(get("/api/v1/instructors/profe_uno/slots"), null, tokenAna).andExpect(jsonPath("$.rating").isEmpty());
		send(get("/api/v1/me/instructor"), null, tokenProfe).andExpect(jsonPath("$.rating").isEmpty());

		rate(booking(fer, Duration.ofHours(1), "COMPLETED"), 3, tokenFer).andExpect(status().isCreated());

		send(get("/api/v1/instructors?branchId=" + sedeSur), null, tokenAna)
				.andExpect(jsonPath("$[0].rating.average").value(4.0))
				.andExpect(jsonPath("$[0].rating.count").value(3));
		send(get("/api/v1/instructors/profe_uno/slots"), null, tokenAna)
				.andExpect(jsonPath("$.rating.average").value(4.0));
		// El instructor ve su promedio, pero nunca quien califico ni cuanto.
		send(get("/api/v1/me/instructor"), null, tokenProfe)
				.andExpect(jsonPath("$.rating.average").value(4.0))
				.andExpect(jsonPath("$.rating.count").value(3));
		send(get("/api/v1/me/instructor-bookings"), null, tokenProfe)
				.andExpect(jsonPath("$[0].myRating").doesNotExist())
				.andExpect(jsonPath("$[0].score").doesNotExist());
	}

}
