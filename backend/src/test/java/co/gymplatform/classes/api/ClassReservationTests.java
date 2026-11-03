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
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.TestcontainersConfiguration;
import tools.jackson.databind.json.JsonMapper;

/** Reservas de clases grupales, inscritos y asistencia (Tarea 8B.4). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class ClassReservationTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de reservas";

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
	private UUID sedeCentro;
	private UUID gerente;
	private UUID profe;
	private UUID rumba;
	private UUID horario;
	private int minutos;

	/** En 2 dias, 2 cupos, con la instructora. */
	private UUID enDosDias;
	private String tokenGerente;
	private String tokenRecepcion;
	private String tokenProfe;
	private String tokenOtroProfe;
	private String tokenAna;
	private String tokenBeto;
	private String tokenCarla;
	private String tokenDani;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sedeSur = insertBranch("Sede Sur Reservas", "sur-reservas");
		sedeCentro = insertBranch("Sede Centro Reservas", "centro-reservas");
		UUID plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_R', 'Mensual Reservas', 'TIME_BASED', 'MONTHS', 1, 'ALL_BRANCHES', 90000) RETURNING id""",
				UUID.class);

		gerente = createUser("gerente@ejemplo.com", "9800000001", "gerente_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code) VALUES (?, 'GYM_ADMIN')", gerente);
		UUID recepcion = createUser("recepcion@ejemplo.com", "9800000002", "recepcion_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'RECEPTIONIST', ?)", recepcion,
				sedeSur);
		profe = createUser("profe.sur@ejemplo.com", "9800000003", "profe_sur");
		UUID otroProfe = createUser("profe.otro@ejemplo.com", "9800000004", "profe_otro");
		for (UUID instructor : new UUID[] { profe, otroProfe }) {
			jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'INSTRUCTOR', ?)", instructor,
					sedeSur);
		}
		jdbc.update("INSERT INTO instructor_profiles (user_id, instructor_type) VALUES (?, 'INTERNAL')", profe);

		UUID ana = createUser("ana@ejemplo.com", "9800000005", "ana_1");
		member(ana, plan, "{\"branchAccess\": \"ALL_BRANCHES\", \"includesGroupClasses\": true}", null, 29);
		UUID beto = createUser("beto@ejemplo.com", "9800000006", "beto_2");
		member(beto, plan, "{\"branchAccess\": \"ALL_BRANCHES\", \"includesGroupClasses\": false}", null, 29);
		UUID carla = createUser("carla@ejemplo.com", "9800000007", "carla_3");
		member(carla, plan, "{\"branchAccess\": \"HOME_BRANCH\", \"includesGroupClasses\": true}", sedeCentro, 29);
		UUID dani = createUser("dani@ejemplo.com", "9800000008", "dani_4");
		member(dani, plan, "{\"branchAccess\": \"ALL_BRANCHES\", \"includesGroupClasses\": true}", null, 0);

		tokenGerente = login("gerente@ejemplo.com");
		tokenRecepcion = login("recepcion@ejemplo.com");
		tokenProfe = login("profe.sur@ejemplo.com");
		tokenOtroProfe = login("profe.otro@ejemplo.com");
		tokenAna = login("ana@ejemplo.com");
		tokenBeto = login("beto@ejemplo.com");
		tokenCarla = login("carla@ejemplo.com");
		tokenDani = login("dani@ejemplo.com");

		rumba = jdbc.queryForObject("INSERT INTO class_types (name) VALUES ('Rumba Reservas') RETURNING id", UUID.class);
		horario = jdbc.queryForObject("""
				INSERT INTO class_schedules (class_type_id, branch_id, instructor_user_id, day_of_week, start_time,
				                             duration_minutes, capacity, valid_from, created_by)
				VALUES (?, ?, ?, 1, '19:00', 60, 2, ?, ?) RETURNING id""", UUID.class, rumba, sedeSur, profe, TODAY,
				gerente);
		enDosDias = session(Duration.ofDays(2), 2);
	}

	// ---------------------------------------------------------------- ayudas

	private ResultActions postAs(String path, Object body, String bearer) throws Exception {
		var request = post(path);
		if (body != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(jsonMapper.writeValueAsString(body));
		}
		if (bearer != null) {
			request.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer);
		}
		return mockMvc.perform(request);
	}

	private ResultActions getAs(String path, String bearer) throws Exception {
		return mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer));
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
		postAs("/api/v1/auth/register", body, null).andExpect(status().isAccepted());
		jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = now() WHERE email = ?", email);
		return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
	}

	/** Miembro verificado con membresia desde hoy hasta hoy + diasExtra. */
	private void member(UUID userId, UUID plan, String snapshot, UUID homeBranch, int diasExtra) {
		jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", userId, gerente, sedeSur);
		jdbc.update("""
				INSERT INTO memberships (user_id, plan_id, sold_at_branch_id, home_branch_id, plan_name_snapshot,
				                         price_cop_snapshot, plan_snapshot, start_date, end_date, origin, registered_by)
				VALUES (?, ?, ?, ?, 'Mensual', 90000, ?::jsonb, ?, ?, 'RECEPTION', ?)""", userId, plan, sedeSur,
				homeBranch, snapshot, TODAY, TODAY.plusDays(diasExtra), gerente);
	}

	private String login(String email) throws Exception {
		String json = postAs("/api/v1/auth/login", Map.of("email", email, "password", PASSWORD), null)
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("accessToken").asString();
	}

	private UUID insertBranch(String name, String slug) {
		return jdbc.queryForObject("INSERT INTO branches (name, slug, status) VALUES (?, ?, 'ACTIVE') RETURNING id",
				UUID.class, name, slug);
	}

	/** Sesion de 60 minutos que empieza dentro de {@code desdeAhora} (negativo = ya empezo). */
	private UUID session(Duration desdeAhora, int cupos) {
		Instant startsAt = NOW.plus(desdeAhora).plusSeconds(++minutos); // inicio unico por horario
		return jdbc.queryForObject("""
				INSERT INTO class_sessions (schedule_id, class_type_id, branch_id, instructor_user_id, starts_at,
				                            ends_at, capacity)
				VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id""", UUID.class, horario, rumba, sedeSur, profe,
				Timestamp.from(startsAt), Timestamp.from(startsAt.plus(Duration.ofHours(1))), cupos);
	}

	private ResultActions reserve(UUID sessionId, String bearer) throws Exception {
		return postAs("/api/v1/classes/sessions/" + sessionId + "/reservations", null, bearer);
	}

	private UUID reservationId(ResultActions result) throws Exception {
		return UUID.fromString(jsonMapper.readTree(result.andReturn().getResponse().getContentAsString()).get("id")
				.asString());
	}

	private int reservedCount(UUID sessionId) {
		return jdbc.queryForObject("SELECT reserved_count FROM class_sessions WHERE id = ?", Integer.class, sessionId);
	}

	// ---------------------------------------------------------------- reservar

	@Test
	void unMiembroReservaYElCupoSeDescuenta() throws Exception {
		reserve(enDosDias, tokenAna)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("BOOKED"))
				.andExpect(jsonPath("$.classTypeName").value("Rumba Reservas"))
				.andExpect(jsonPath("$.branchName").value("Sede Sur Reservas"));
		assertThat(reservedCount(enDosDias)).isEqualTo(1);

		getAs("/api/v1/me/class-reservations", tokenAna)
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].sessionId").value(enDosDias.toString()));
		getAs("/api/v1/classes?branchId=" + sedeSur, tokenAna)
				.andExpect(jsonPath("$[?(@.id == '" + enDosDias + "')].reservedByMe").value(true))
				.andExpect(jsonPath("$[?(@.id == '" + enDosDias + "')].availableSpots").value(1));
	}

	@Test
	void noSeReservaDosVecesNiUnaClaseLlena() throws Exception {
		reserve(enDosDias, tokenAna).andExpect(status().isCreated());
		reserve(enDosDias, tokenAna)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ALREADY_BOOKED"));

		UUID llena = session(Duration.ofDays(3), 1);
		jdbc.update("UPDATE class_sessions SET reserved_count = capacity WHERE id = ?", llena);
		reserve(llena, tokenAna)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("SESSION_FULL"));
		assertThat(reservedCount(enDosDias)).isEqualTo(1);
	}

	@Test
	void laMembresiaDebeIncluirClasesLaSedeYElDiaDeLaClase() throws Exception {
		reserve(enDosDias, tokenBeto)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("PLAN_EXCLUDES_GROUP_CLASSES"));
		reserve(enDosDias, tokenCarla)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("MEMBERSHIP_REQUIRED"));
		// La de Dani vence hoy y la clase es en 2 dias.
		reserve(enDosDias, tokenDani)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("MEMBERSHIP_ENDS_BEFORE_CLASS"));
		reserve(enDosDias, tokenGerente)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("MEMBERSHIP_REQUIRED"));
		assertThat(reservedCount(enDosDias)).isZero();
	}

	@Test
	void soloSeReservanClasesFuturasAbiertasYNoCanceladas() throws Exception {
		reserve(session(Duration.ofDays(9), 10), tokenAna)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("BOOKING_NOT_OPEN"));
		reserve(session(Duration.ofMinutes(-10), 10), tokenAna)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("SESSION_STARTED"));
		UUID cancelada = session(Duration.ofDays(1), 10);
		jdbc.update("""
				UPDATE class_sessions SET status = 'CANCELLED', cancelled_at = now(), cancellation_reason = 'Festivo'
				WHERE id = ?""", cancelada);
		reserve(cancelada, tokenAna)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("SESSION_CANCELLED"));
		reserve(UUID.randomUUID(), tokenAna)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("SESSION_NOT_FOUND"));
	}

	@Test
	void maximoTresReservasFuturasALaVez() throws Exception {
		UUID primera = reservationId(reserve(enDosDias, tokenAna).andExpect(status().isCreated()));
		reserve(session(Duration.ofDays(3), 10), tokenAna).andExpect(status().isCreated());
		reserve(session(Duration.ofDays(4), 10), tokenAna).andExpect(status().isCreated());
		UUID cuarta = session(Duration.ofDays(5), 10);

		reserve(cuarta, tokenAna)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("MAX_ACTIVE_RESERVATIONS"));

		postAs("/api/v1/me/class-reservations/" + primera + "/cancel", null, tokenAna).andExpect(status().isOk());
		reserve(cuarta, tokenAna).andExpect(status().isCreated());
	}

	// ---------------------------------------------------------------- cancelar

	@Test
	void cancelarLiberaElCupoYSePuedeVolverAReservar() throws Exception {
		UUID reserva = reservationId(reserve(enDosDias, tokenAna));

		// Nadie cancela la reserva de otra persona (ni sabe si existe).
		postAs("/api/v1/me/class-reservations/" + reserva + "/cancel", null, tokenBeto)
				.andExpect(status().isNotFound());

		postAs("/api/v1/me/class-reservations/" + reserva + "/cancel", null, tokenAna)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CANCELLED_BY_MEMBER"));
		assertThat(reservedCount(enDosDias)).isZero();
		postAs("/api/v1/me/class-reservations/" + reserva + "/cancel", null, tokenAna)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("RESERVATION_NOT_ACTIVE"));

		reserve(enDosDias, tokenAna).andExpect(status().isCreated());
		assertThat(reservedCount(enDosDias)).isEqualTo(1);
	}

	@Test
	void noSeCancelaConMenosDeDosHorasDeAnticipacion() throws Exception {
		UUID reserva = reservationId(reserve(session(Duration.ofMinutes(90), 10), tokenAna));

		postAs("/api/v1/me/class-reservations/" + reserva + "/cancel", null, tokenAna)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("CANCELLATION_TOO_LATE"));
	}

	// -------------------------------------------------- inscritos y asistencia

	@Test
	void losInscritosLosVenSoloSuInstructorYElPersonalDeLaSede() throws Exception {
		reserve(enDosDias, tokenAna).andExpect(status().isCreated());
		String lista = "/api/v1/staff/class-sessions/" + enDosDias + "/attendees";

		getAs(lista, tokenProfe)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.booked").value(1))
				.andExpect(jsonPath("$.capacity").value(2))
				.andExpect(jsonPath("$.attendees[0].alias").value("ana_1"))
				.andExpect(jsonPath("$.attendees[0].fullName").value("Persona Prueba"))
				.andExpect(jsonPath("$.attendees[0].documentNumber").doesNotExist())
				.andExpect(jsonPath("$.attendees[0].userId").doesNotExist());
		getAs(lista, tokenRecepcion).andExpect(status().isOk());
		getAs(lista, tokenGerente).andExpect(status().isOk());

		getAs(lista, tokenOtroProfe).andExpect(status().isForbidden());
		getAs(lista, tokenAna).andExpect(status().isForbidden());
	}

	@Test
	void elInstructorMarcaLaAsistenciaCuandoLaClaseYaEmpezo() throws Exception {
		UUID enCurso = session(Duration.ofMinutes(-10), 10);
		UUID ana = jdbc.queryForObject("SELECT id FROM users WHERE email = 'ana@ejemplo.com'", UUID.class);
		UUID reserva = jdbc.queryForObject(
				"INSERT INTO class_reservations (session_id, user_id) VALUES (?, ?) RETURNING id", UUID.class, enCurso,
				ana);
		String marcar = "/api/v1/staff/class-reservations/" + reserva + "/attendance";

		postAs(marcar, Map.of("attendance", "ATTENDED"), tokenOtroProfe).andExpect(status().isForbidden());
		postAs(marcar, Map.of("attendance", "TAL_VEZ"), tokenProfe)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
		postAs(marcar, Map.of("attendance", "ATTENDED"), tokenProfe)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.attendance").value("ATTENDED"));
		assertThat(jdbc.queryForObject("SELECT attendance_marked_by FROM class_reservations WHERE id = ?", UUID.class,
				reserva)).isEqualTo(profe);

		// Una clase dentro de 2 dias todavia no admite asistencia.
		UUID futura = reservationId(reserve(enDosDias, tokenAna));
		postAs("/api/v1/staff/class-reservations/" + futura + "/attendance", Map.of("attendance", "NO_SHOW"),
				tokenRecepcion)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("ATTENDANCE_TOO_EARLY"));
	}

}
