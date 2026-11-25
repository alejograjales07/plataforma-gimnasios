package co.gymplatform.classes.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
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
import co.gymplatform.classes.application.ClassReminderService;
import co.gymplatform.classes.application.PersonalBookingService;
import tools.jackson.databind.json.JsonMapper;

/** Avisos de clases personalizadas e instructores (Tarea 10.6). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class PersonalClassNotificationTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de avisos personales";

	private static final ZoneId BOGOTA = ZoneId.of("America/Bogota");
	private static final LocalDate TODAY = LocalDate.now(BOGOTA);
	private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MINUTES);

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private PersonalBookingService bookingService;

	@Autowired
	private ClassReminderService reminderService;

	private MockMvc mockMvc;

	private UUID sedeSur;
	private UUID gerente;
	private UUID profe;
	private UUID ana;
	private UUID membresiaAna;
	private String tokenGerente;
	private String tokenProfe;
	private String tokenAna;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sedeSur = jdbc.queryForObject(
				"INSERT INTO branches (name, slug, status) VALUES ('Sede Sur Personal', 'sur-personal', 'ACTIVE') RETURNING id",
				UUID.class);
		gerente = createUser("gerente@ejemplo.com", "9920000001", "gerente_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code) VALUES (?, 'GYM_ADMIN')", gerente);
		profe = createUser("profe.uno@ejemplo.com", "9920000002", "profe_uno");
		jdbc.update("INSERT INTO instructor_profiles (user_id, instructor_type, display_name) VALUES (?, 'EXTERNAL', ?)",
				profe, "Profe Carla");
		jdbc.update("""
				INSERT INTO instructor_authorizations (instructor_user_id, branch_id, status, decided_by, decided_at)
				VALUES (?, ?, 'APPROVED', ?, now())""", profe, sedeSur, gerente);
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'INSTRUCTOR', ?)", profe, sedeSur);
		UUID plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_PA', 'Mensual Personal', 'TIME_BASED', 'MONTHS', 1, 'ALL_BRANCHES', 90000) RETURNING id""",
				UUID.class);
		ana = createUser("ana@ejemplo.com", "9920000003", "ana_1");
		jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", ana, gerente, sedeSur);
		membresiaAna = jdbc.queryForObject("""
				INSERT INTO memberships (user_id, plan_id, sold_at_branch_id, plan_name_snapshot, price_cop_snapshot,
				                         plan_snapshot, start_date, end_date, origin, registered_by)
				VALUES (?, ?, ?, 'Mensual', 90000, '{"branchAccess": "ALL_BRANCHES"}'::jsonb, ?, ?, 'RECEPTION', ?)
				RETURNING id""", UUID.class, ana, plan, sedeSur, TODAY, TODAY.plusDays(29), gerente);

		tokenGerente = login("gerente@ejemplo.com");
		tokenProfe = login("profe.uno@ejemplo.com");
		tokenAna = login("ana@ejemplo.com");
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

	private UUID idOf(ResultActions result) throws Exception {
		return UUID.fromString(jsonMapper.readTree(result.andReturn().getResponse().getContentAsString()).get("id")
				.asString());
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

	/** Franja de 1 hora de la Profe Carla en Sur que empieza dentro de {@code fromNow}. */
	private UUID slot(Duration fromNow, String status) {
		Instant startsAt = NOW.plus(fromNow);
		return jdbc.queryForObject("""
				INSERT INTO instructor_slots (instructor_user_id, branch_id, starts_at, ends_at, price_cop, status)
				VALUES (?, ?, ?, ?, 50000, ?) RETURNING id""", UUID.class, profe, sedeSur, Timestamp.from(startsAt),
				Timestamp.from(startsAt.plus(Duration.ofHours(1))), status);
	}

	/** Ana solicita una franja que empieza en 2 dias (por la API). */
	private UUID anaRequests() throws Exception {
		return anaRequests(Duration.ofDays(2));
	}

	/** Las franjas de un instructor no se pueden cruzar: cada solicitud usa una hora distinta. */
	private UUID anaRequests(Duration fromNow) throws Exception {
		return idOf(send(post("/api/v1/instructor-slots/" + slot(fromNow, "OPEN") + "/bookings"), null, tokenAna)
				.andExpect(status().isCreated()));
	}

	/** Reserva confirmada (insertada directamente) en una franja que empieza en {@code fromNow}. */
	private UUID confirmedBooking(Duration fromNow, Instant confirmedAt) {
		return jdbc.queryForObject("""
				INSERT INTO personal_bookings (slot_id, member_id, instructor_user_id, price_cop_snapshot, status,
				                               confirmed_at)
				VALUES (?, ?, ?, 50000, 'CONFIRMED', ?) RETURNING id""", UUID.class, slot(fromNow, "BOOKED"), ana, profe,
				Timestamp.from(confirmedAt));
	}

	private List<Map<String, Object>> notices(UUID userId) {
		return jdbc.queryForList("""
				SELECT n.category, n.type, n.title, n.body,
				       (SELECT count(*) FROM notification_deliveries d WHERE d.notification_id = n.id) AS emails
				FROM notifications n WHERE n.user_id = ? ORDER BY n.created_at""", userId);
	}

	private List<Map<String, Object>> notices(UUID userId, String type) {
		return notices(userId).stream().filter(n -> type.equals(n.get("type"))).toList();
	}

	// ---------------------------------------------------------------- reservas

	@Test
	void laSolicitudLlegaAlInstructorYLaConfirmacionAlMiembro() throws Exception {
		UUID reserva = anaRequests();

		assertThat(notices(profe)).singleElement().satisfies(n -> {
			assertThat(n.get("category")).isEqualTo("INSTRUCTOR");
			assertThat(n.get("type")).isEqualTo("PERSONAL_BOOKING_REQUESTED");
			assertThat(n.get("title")).isEqualTo("Nueva solicitud de clase personalizada");
			assertThat((String) n.get("body")).startsWith("ana_1 quiere tomar tu franja del ")
					.contains("en Sede Sur Personal").doesNotContain("Persona Prueba");
			assertThat(((Number) n.get("emails")).intValue()).isEqualTo(1);
		});

		send(post("/api/v1/me/instructor-bookings/" + reserva + "/confirm"), null, tokenProfe)
				.andExpect(status().isOk());
		assertThat(notices(ana)).singleElement().satisfies(n -> {
			assertThat(n.get("category")).isEqualTo("CLASS_CHANGES");
			assertThat(n.get("title")).isEqualTo("Tu clase personalizada fue confirmada");
			assertThat((String) n.get("body")).startsWith("Profe Carla confirmó tu clase del ")
					.contains("El pago se acuerda directamente con el instructor");
		});
	}

	@Test
	void cadaCancelacionLeLlegaALaOtraParte() throws Exception {
		UUID primera = anaRequests();
		send(post("/api/v1/me/personal-bookings/" + primera + "/cancel"), null, tokenAna).andExpect(status().isOk());
		assertThat(notices(profe, "PERSONAL_BOOKING_CANCELLED")).singleElement()
				.satisfies(n -> assertThat(n.get("title")).isEqualTo("ana_1 canceló su clase personalizada"));

		UUID segunda = anaRequests(Duration.ofDays(3));
		send(post("/api/v1/me/instructor-bookings/" + segunda + "/cancel"), Map.of("reason", "Tengo un compromiso"),
				tokenProfe).andExpect(status().isOk());
		assertThat(notices(ana, "PERSONAL_BOOKING_CANCELLED")).singleElement().satisfies(n -> {
			assertThat(n.get("title")).isEqualTo("Tu solicitud de clase personalizada no fue aceptada");
			assertThat((String) n.get("body")).endsWith("Motivo: Tengo un compromiso");
		});
	}

	@Test
	void unaSolicitudSinConfirmarAvisaAlMiembroCuandoVence() {
		UUID franja = slot(Duration.ofMinutes(-1), "BOOKED");
		jdbc.update("""
				INSERT INTO personal_bookings (slot_id, member_id, instructor_user_id, price_cop_snapshot)
				VALUES (?, ?, ?, 50000)""", franja, ana, profe);

		assertThat(bookingService.expireUnconfirmed()).isEqualTo(1);

		assertThat(notices(ana)).singleElement().satisfies(n -> {
			assertThat(n.get("type")).isEqualTo("PERSONAL_BOOKING_EXPIRED");
			assertThat((String) n.get("body")).startsWith("Profe Carla no confirmó a tiempo tu solicitud del ");
		});
	}

	@Test
	void unaClaseRealizadaInvitaACalificarUnaSolaVez() throws Exception {
		UUID reserva = confirmedBooking(Duration.ofHours(-2), NOW.minus(Duration.ofDays(1)));

		send(post("/api/v1/me/instructor-bookings/" + reserva + "/outcome"), Map.of("outcome", "COMPLETED"), tokenProfe)
				.andExpect(status().isOk());
		send(post("/api/v1/me/instructor-bookings/" + reserva + "/outcome"), Map.of("outcome", "NO_SHOW"), tokenProfe)
				.andExpect(status().isOk());
		send(post("/api/v1/me/instructor-bookings/" + reserva + "/outcome"), Map.of("outcome", "COMPLETED"), tokenProfe)
				.andExpect(status().isOk());

		assertThat(notices(ana)).singleElement().satisfies(n -> {
			assertThat(n.get("type")).isEqualTo("PERSONAL_BOOKING_RATE");
			assertThat(n.get("title")).isEqualTo("¿Cómo te fue con Profe Carla?");
			assertThat((String) n.get("body")).contains("Tienes 30 días para hacerlo");
		});
	}

	@Test
	void elRecordatorioLlegaAlMiembroYAlInstructor() {
		UUID reserva = confirmedBooking(Duration.ofHours(3), NOW.minus(Duration.ofDays(1)));
		Instant clase = NOW.plus(Duration.ofHours(3));

		assertThat(reminderService.remind(clase.minus(Duration.ofHours(1)))).isEqualTo(2);
		assertThat(reminderService.remind(clase.minus(Duration.ofMinutes(30)))).isZero();

		assertThat(notices(ana)).singleElement().satisfies(n -> {
			assertThat(n.get("type")).isEqualTo("PERSONAL_CLASS_REMINDER");
			assertThat((String) n.get("body")).startsWith("Tu clase con Profe Carla es el ");
			assertThat(((Number) n.get("emails")).intValue()).isZero();
		});
		assertThat(notices(profe)).singleElement()
				.satisfies(n -> assertThat((String) n.get("body")).startsWith("Tu clase con ana_1 es el "));
		assertThat(reserva).isNotNull();
	}

	// ------------------------------------------------- cancelaciones del gimnasio

	@Test
	void retirarAlInstructorAvisaAAmbosSinContarleAlMiembroElMotivoInterno() throws Exception {
		anaRequests();
		UUID autorizacion = jdbc.queryForObject(
				"SELECT id FROM instructor_authorizations WHERE instructor_user_id = ? AND branch_id = ?", UUID.class,
				profe, sedeSur);

		send(post("/api/v1/admin/instructor-authorizations/" + autorizacion + "/revoke"),
				Map.of("reason", "Incumplió el reglamento"), tokenGerente).andExpect(status().isOk());

		assertThat(notices(ana)).singleElement().satisfies(n -> {
			assertThat(n.get("title")).isEqualTo("Tu clase personalizada fue cancelada");
			assertThat((String) n.get("body")).endsWith("Motivo: El instructor ya no está disponible en esta sede.")
					.doesNotContain("reglamento");
		});
		assertThat(notices(profe, "INSTRUCTOR_REVOKED")).singleElement().satisfies(n -> {
			assertThat(n.get("title")).isEqualTo("Tu autorización como instructor fue retirada");
			assertThat((String) n.get("body")).contains("Motivo: Incumplió el reglamento")
					.endsWith("Se canceló 1 clase personalizada pendiente.");
		});
	}

	@Test
	void anularLaMembresiaAvisaAlInstructorSinDecirPorQue() throws Exception {
		anaRequests();

		send(post("/api/v1/staff/memberships/" + membresiaAna + "/cancel"), Map.of("reason", "Devolución del dinero"),
				tokenGerente).andExpect(status().isOk());

		assertThat(notices(profe, "PERSONAL_BOOKING_CANCELLED")).singleElement().satisfies(n -> {
			assertThat(n.get("title")).isEqualTo("Se canceló una clase personalizada");
			assertThat((String) n.get("body")).endsWith("fue cancelada por el gimnasio.").doesNotContain("membresía")
					.doesNotContain("Devolución");
		});
		// La miembro recibe el aviso de membresia anulada y el resumen de reservas canceladas.
		assertThat(notices(ana, "CLASS_BOOKINGS_CANCELLED")).hasSize(1);
		assertThat(notices(ana, "PERSONAL_BOOKING_CANCELLED")).isEmpty();
	}

	@Test
	void cerrarLaSedeAvisaAlMiembroYAlInstructor() throws Exception {
		anaRequests();

		send(post("/api/v1/admin/branches/" + sedeSur + "/deactivate"), Map.of("reason", "Remodelación"), tokenGerente)
				.andExpect(status().isOk());

		assertThat(notices(ana)).singleElement()
				.satisfies(n -> assertThat((String) n.get("body")).endsWith("Motivo: Remodelación"));
		assertThat(notices(profe, "PERSONAL_BOOKING_CANCELLED")).hasSize(1);
	}

	// ---------------------------------------------------------- autorizaciones

	@Test
	void laSolicitudDeInstructorAprobadaORechazadaLeLlegaALaPersona() throws Exception {
		UUID beto = createUser("beto@ejemplo.com", "9920000004", "beto_2");
		UUID dani = createUser("dani@ejemplo.com", "9920000005", "dani_4");
		send(post("/api/v1/me/instructor-applications"), Map.of("branchIds", List.of(sedeSur), "displayName", "Profe Beto"),
				login("beto@ejemplo.com")).andExpect(status().is2xxSuccessful());
		send(post("/api/v1/me/instructor-applications"), Map.of("branchIds", List.of(sedeSur), "displayName", "Profe Dani"),
				login("dani@ejemplo.com")).andExpect(status().is2xxSuccessful());
		UUID solicitudBeto = jdbc.queryForObject(
				"SELECT id FROM instructor_authorizations WHERE instructor_user_id = ?", UUID.class, beto);
		UUID solicitudDani = jdbc.queryForObject(
				"SELECT id FROM instructor_authorizations WHERE instructor_user_id = ?", UUID.class, dani);

		send(post("/api/v1/admin/instructor-authorizations/" + solicitudBeto + "/approve"), null, tokenGerente)
				.andExpect(status().isOk());
		send(post("/api/v1/admin/instructor-authorizations/" + solicitudDani + "/reject"),
				Map.of("reason", "Falta la certificación"), tokenGerente).andExpect(status().isOk());

		assertThat(notices(beto)).singleElement().satisfies(n -> {
			assertThat(n.get("type")).isEqualTo("INSTRUCTOR_APPROVED");
			assertThat(n.get("title")).isEqualTo("Ya eres instructor en Sede Sur Personal");
		});
		assertThat(notices(dani)).singleElement().satisfies(n -> {
			assertThat(n.get("type")).isEqualTo("INSTRUCTOR_REJECTED");
			assertThat((String) n.get("body")).endsWith("Motivo: Falta la certificación");
		});
	}

}
