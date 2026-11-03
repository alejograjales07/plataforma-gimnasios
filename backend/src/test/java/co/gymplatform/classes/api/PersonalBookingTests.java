package co.gymplatform.classes.api;

import static org.assertj.core.api.Assertions.assertThat;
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
import co.gymplatform.classes.application.PersonalBookingService;
import tools.jackson.databind.json.JsonMapper;

/** Reservas de clases personalizadas (Tarea 8B.7, parte 2). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class PersonalBookingTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas personalizadas";

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Bogota"));
	private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MINUTES);

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private PersonalBookingService bookingService;

	private MockMvc mockMvc;

	private UUID sedeSur;
	private UUID sedeCentro;
	private UUID gerente;
	private UUID plan;
	private UUID profe;
	private UUID ana;
	private String tokenProfe;
	private String tokenOtroProfe;
	private String tokenAna;
	private String tokenEva;
	private String tokenBeto;
	private String tokenCarla;
	private String tokenDani;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sedeSur = insertBranch("Sede Sur Personalizadas", "sur-personalizadas");
		sedeCentro = insertBranch("Sede Centro Personalizadas", "centro-personalizadas");
		gerente = createUser("gerente@ejemplo.com", "9930000001", "gerente_1");
		plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_P', 'Mensual Personalizadas', 'TIME_BASED', 'MONTHS', 1, 'ALL_BRANCHES', 90000) RETURNING id""",
				UUID.class);
		profe = createUser("profe.uno@ejemplo.com", "9930000002", "profe_uno");
		UUID otro = createUser("profe.dos@ejemplo.com", "9930000003", "profe_dos");
		instructor(profe, "Profe Carla");
		instructor(otro, "Profe Diego");
		// Ana: plan SIN clases grupales (como el pase de un dia, pero de un mes): igual puede tomar personalizadas.
		ana = createUser("ana@ejemplo.com", "9930000004", "ana_1");
		member(ana, "{\"branchAccess\": \"ALL_BRANCHES\"}", null, 29);
		UUID eva = createUser("eva@ejemplo.com", "9930000005", "eva_5");
		member(eva, "{\"branchAccess\": \"ALL_BRANCHES\"}", null, 29);
		UUID carla = createUser("carla@ejemplo.com", "9930000006", "carla_3");
		member(carla, "{\"branchAccess\": \"HOME_BRANCH\"}", sedeCentro, 29);
		UUID dani = createUser("dani@ejemplo.com", "9930000007", "dani_4");
		member(dani, "{\"branchAccess\": \"ALL_BRANCHES\"}", null, 0);
		createUser("beto@ejemplo.com", "9930000008", "beto_2");

		tokenProfe = login("profe.uno@ejemplo.com");
		tokenOtroProfe = login("profe.dos@ejemplo.com");
		tokenAna = login("ana@ejemplo.com");
		tokenEva = login("eva@ejemplo.com");
		tokenBeto = login("beto@ejemplo.com");
		tokenCarla = login("carla@ejemplo.com");
		tokenDani = login("dani@ejemplo.com");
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

	/** Instructor externo aprobado en Sur. */
	private void instructor(UUID userId, String displayName) {
		jdbc.update("INSERT INTO instructor_profiles (user_id, instructor_type, display_name) VALUES (?, 'EXTERNAL', ?)",
				userId, displayName);
		jdbc.update("""
				INSERT INTO instructor_authorizations (instructor_user_id, branch_id, status, decided_by, decided_at)
				VALUES (?, ?, 'APPROVED', ?, now())""", userId, sedeSur, gerente);
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'INSTRUCTOR', ?)", userId, sedeSur);
	}

	private void member(UUID userId, String snapshot, UUID homeBranch, int extraDays) {
		jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", userId, gerente, sedeSur);
		jdbc.update("""
				INSERT INTO memberships (user_id, plan_id, sold_at_branch_id, home_branch_id, plan_name_snapshot,
				                         price_cop_snapshot, plan_snapshot, start_date, end_date, origin, registered_by)
				VALUES (?, ?, ?, ?, 'Mensual', 90000, ?::jsonb, ?, ?, 'RECEPTION', ?)""", userId, plan, sedeSur, homeBranch,
				snapshot, TODAY, TODAY.plusDays(extraDays), gerente);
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

	/** Franja de 1 hora de la Profe Carla en Sur que empieza dentro de {@code fromNow}. */
	private UUID slot(Duration fromNow, String status) {
		Instant startsAt = NOW.plus(fromNow);
		return jdbc.queryForObject("""
				INSERT INTO instructor_slots (instructor_user_id, branch_id, starts_at, ends_at, price_cop, status)
				VALUES (?, ?, ?, ?, 50000, ?) RETURNING id""", UUID.class, profe, sedeSur, Timestamp.from(startsAt),
				Timestamp.from(startsAt.plus(Duration.ofHours(1))), status);
	}

	private ResultActions request(UUID slotId, String bearer) throws Exception {
		return send(post("/api/v1/instructor-slots/" + slotId + "/bookings"), null, bearer);
	}

	private UUID idOf(ResultActions result) throws Exception {
		return UUID.fromString(jsonMapper.readTree(result.andReturn().getResponse().getContentAsString()).get("id")
				.asString());
	}

	private String slotStatus(UUID slotId) {
		return jdbc.queryForObject("SELECT status FROM instructor_slots WHERE id = ?", String.class, slotId);
	}

	private ResultActions asInstructor(UUID bookingId, String action, Object body, String bearer) throws Exception {
		return send(post("/api/v1/me/instructor-bookings/" + bookingId + "/" + action), body, bearer);
	}

	/** Reserva ya confirmada en una franja que empezo hace {@code ago}. */
	private UUID pastConfirmedBooking(Duration ago) {
		UUID franja = slot(ago.negated(), "BOOKED");
		return jdbc.queryForObject("""
				INSERT INTO personal_bookings (slot_id, member_id, instructor_user_id, price_cop_snapshot, status,
				                               confirmed_at)
				VALUES (?, ?, ?, 50000, 'CONFIRMED', now()) RETURNING id""", UUID.class, franja, ana, profe);
	}

	// ----------------------------------------------- solicitar y confirmar

	@Test
	void unMiembroSolicitaYElInstructorConfirma() throws Exception {
		UUID franja = slot(Duration.ofDays(2), "OPEN");

		UUID reserva = idOf(request(franja, tokenAna)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("REQUESTED"))
				.andExpect(jsonPath("$.instructorName").value("Profe Carla"))
				.andExpect(jsonPath("$.instructorAlias").value("profe_uno"))
				.andExpect(jsonPath("$.priceCop").value(50000))
				.andExpect(jsonPath("$.paymentNotice").value("El pago se acuerda directamente con el instructor."))
				.andExpect(jsonPath("$.memberId").doesNotExist()));
		assertThat(slotStatus(franja)).isEqualTo("BOOKED");
		send(get("/api/v1/instructors/profe_uno/slots"), null, tokenEva).andExpect(jsonPath("$.slots.length()").value(0));

		send(get("/api/v1/me/instructor-bookings"), null, tokenProfe)
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].memberAlias").value("ana_1"))
				.andExpect(jsonPath("$[0].memberName").value("Persona Prueba"))
				.andExpect(jsonPath("$[0].documentNumber").doesNotExist());
		asInstructor(reserva, "confirm", null, tokenOtroProfe).andExpect(status().isNotFound());
		asInstructor(reserva, "confirm", null, tokenProfe)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONFIRMED"));
		asInstructor(reserva, "confirm", null, tokenProfe)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("BOOKING_NOT_REQUESTED"));
		send(get("/api/v1/me/personal-bookings"), null, tokenAna)
				.andExpect(jsonPath("$[0].status").value("CONFIRMED"));
	}

	@Test
	void unaFranjaLaTomaUnaSolaPersonaYNadieReservaLaSuya() throws Exception {
		UUID franja = slot(Duration.ofDays(2), "OPEN");
		request(franja, tokenAna).andExpect(status().isCreated());

		request(franja, tokenEva)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("SLOT_NOT_AVAILABLE"));
		request(slot(Duration.ofDays(3), "OPEN"), tokenProfe)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("CANNOT_BOOK_OWN_SLOT"));
	}

	@Test
	void laMembresiaDebeDarAccesoALaSedeYCubrirElDiaDeLaClase() throws Exception {
		UUID franja = slot(Duration.ofDays(2), "OPEN");

		request(franja, tokenBeto).andExpect(jsonPath("$.code").value("MEMBERSHIP_REQUIRED"));
		request(franja, tokenCarla).andExpect(jsonPath("$.code").value("MEMBERSHIP_REQUIRED"));
		request(franja, tokenDani).andExpect(jsonPath("$.code").value("MEMBERSHIP_ENDS_BEFORE_CLASS"));
		request(slot(Duration.ofHours(-1), "OPEN"), tokenAna).andExpect(jsonPath("$.code").value("SLOT_STARTED"));
		request(UUID.randomUUID(), tokenAna)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("SLOT_NOT_FOUND"));
		assertThat(slotStatus(franja)).isEqualTo("OPEN");
	}

	@Test
	void maximoTresClasesPersonalizadasPendientesALaVez() throws Exception {
		UUID primera = idOf(request(slot(Duration.ofDays(2), "OPEN"), tokenAna).andExpect(status().isCreated()));
		request(slot(Duration.ofDays(3), "OPEN"), tokenAna).andExpect(status().isCreated());
		request(slot(Duration.ofDays(4), "OPEN"), tokenAna).andExpect(status().isCreated());
		UUID cuarta = slot(Duration.ofDays(5), "OPEN");

		request(cuarta, tokenAna)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("MAX_ACTIVE_PERSONAL_BOOKINGS"));
		send(post("/api/v1/me/personal-bookings/" + primera + "/cancel"), null, tokenAna).andExpect(status().isOk());
		request(cuarta, tokenAna).andExpect(status().isCreated());
	}

	// --------------------------------------------------------- cancelaciones

	@Test
	void lasCancelacionesRespetanLosPlazosYReabrenLaFranja() throws Exception {
		UUID pronto = slot(Duration.ofHours(6), "OPEN");

		// Una solicitud sin confirmar se cancela cuando sea (antes de la clase).
		UUID solicitud = idOf(request(pronto, tokenAna));
		send(post("/api/v1/me/personal-bookings/" + solicitud + "/cancel"), null, tokenAna)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CANCELLED_BY_MEMBER"));
		assertThat(slotStatus(pronto)).isEqualTo("OPEN");

		// Una confirmada, solo hasta 12 horas antes.
		UUID confirmada = idOf(request(pronto, tokenAna).andExpect(status().isCreated()));
		asInstructor(confirmada, "confirm", null, tokenProfe).andExpect(status().isOk());
		send(post("/api/v1/me/personal-bookings/" + confirmada + "/cancel"), null, tokenAna)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("CANCELLATION_TOO_LATE"));
		send(post("/api/v1/me/personal-bookings/" + confirmada + "/cancel"), null, tokenEva)
				.andExpect(status().isNotFound());

		// El instructor cancela cuando sea, pero con motivo.
		asInstructor(confirmada, "cancel", Map.of(), tokenProfe)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		asInstructor(confirmada, "cancel", Map.of("reason", "Incapacidad médica"), tokenProfe)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CANCELLED_BY_INSTRUCTOR"));
		assertThat(slotStatus(pronto)).isEqualTo("OPEN");
		send(get("/api/v1/me/personal-bookings"), null, tokenAna)
				.andExpect(jsonPath("$.length()").value(2))
				.andExpect(jsonPath("$[1].id").value(confirmada.toString()))
				.andExpect(jsonPath("$[1].cancellationReason").value("Incapacidad médica"))
				.andExpect(jsonPath("$[1].cancellableUntil").isEmpty());
	}

	// ------------------------------------------------------------- resultado

	@Test
	void despuesDeLaClaseElInstructorMarcaSiSeRealizo() throws Exception {
		UUID pasada = pastConfirmedBooking(Duration.ofHours(2));
		String resultado = "/api/v1/me/instructor-bookings/" + pasada + "/outcome";

		send(post(resultado), Map.of("outcome", "COMPLETED"), tokenOtroProfe).andExpect(status().isNotFound());
		send(post(resultado), Map.of("outcome", "TAL_VEZ"), tokenProfe)
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		send(post(resultado), Map.of("outcome", "COMPLETED"), tokenProfe)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("COMPLETED"));
		// Se puede corregir (mientras nadie la haya calificado).
		send(post(resultado), Map.of("outcome", "NO_SHOW"), tokenProfe)
				.andExpect(jsonPath("$.status").value("NO_SHOW"));

		UUID futura = idOf(request(slot(Duration.ofDays(2), "OPEN"), tokenAna));
		asInstructor(futura, "confirm", null, tokenProfe).andExpect(status().isOk());
		send(post("/api/v1/me/instructor-bookings/" + futura + "/outcome"), Map.of("outcome", "COMPLETED"), tokenProfe)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("OUTCOME_TOO_EARLY"));
	}

	@Test
	void unaSolicitudQueNadieConfirmaATiempoSeCancelaSola() throws Exception {
		UUID empezada = slot(Duration.ofMinutes(-30), "BOOKED");
		UUID vencida = jdbc.queryForObject("""
				INSERT INTO personal_bookings (slot_id, member_id, instructor_user_id, price_cop_snapshot)
				VALUES (?, ?, ?, 50000) RETURNING id""", UUID.class, empezada, ana, profe);
		UUID futura = idOf(request(slot(Duration.ofDays(2), "OPEN"), tokenAna));

		assertThat(bookingService.expireUnconfirmed()).isEqualTo(1);

		assertThat(jdbc.queryForMap("SELECT status, cancellation_reason FROM personal_bookings WHERE id = ?", vencida))
				.containsEntry("status", "CANCELLED_BY_GYM")
				.containsEntry("cancellation_reason", "No fue confirmada a tiempo");
		assertThat(jdbc.queryForObject("SELECT status FROM personal_bookings WHERE id = ?", String.class, futura))
				.isEqualTo("REQUESTED");
	}

}
