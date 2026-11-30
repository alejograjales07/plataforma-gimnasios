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
import java.util.HashMap;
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
import tools.jackson.databind.json.JsonMapper;

/** Avisos de clases grupales y recordatorio de clase (Tarea 10.5). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class ClassNotificationTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de avisos grupales";

	private static final ZoneId BOGOTA = ZoneId.of("America/Bogota");
	private static final LocalDate TODAY = LocalDate.now(BOGOTA);
	private static final LocalDate TOMORROW = TODAY.plusDays(1);

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private ClassReminderService reminderService;

	private MockMvc mockMvc;

	private UUID sedeSur;
	private UUID gerente;
	private UUID ana;
	private UUID beto;
	private UUID membresiaAna;
	private UUID horario;
	private UUID manana;
	private UUID reservaAna;
	private UUID reservaBeto;
	private String tokenGerente;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sedeSur = jdbc.queryForObject(
				"INSERT INTO branches (name, slug, status) VALUES ('Sede Sur Avisos', 'sur-avisos', 'ACTIVE') RETURNING id",
				UUID.class);
		gerente = createUser("gerente@ejemplo.com", "9940000001", "gerente_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code) VALUES (?, 'GYM_ADMIN')", gerente);
		UUID plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_GRUPAL', 'Mensual Grupal', 'TIME_BASED', 'MONTHS', 1, 'ALL_BRANCHES', 90000) RETURNING id""",
				UUID.class);
		ana = createUser("ana@ejemplo.com", "9940000002", "ana_1");
		membresiaAna = member(ana, plan);
		beto = createUser("beto@ejemplo.com", "9940000003", "beto_2");
		member(beto, plan);
		tokenGerente = login("gerente@ejemplo.com");

		UUID rumba = jdbc.queryForObject("INSERT INTO class_types (name) VALUES ('Rumba Avisos') RETURNING id",
				UUID.class);
		Map<String, Object> body = new HashMap<>();
		body.put("classTypeId", rumba);
		body.put("branchId", sedeSur);
		body.put("dayOfWeek", TOMORROW.getDayOfWeek().getValue());
		body.put("startTime", "19:00");
		body.put("durationMinutes", 60);
		body.put("capacity", 10);
		horario = idOf(send(post("/api/v1/admin/class-schedules"), body, tokenGerente).andExpect(status().isCreated()));
		manana = jdbc.queryForObject(
				"SELECT id FROM class_sessions WHERE schedule_id = ? ORDER BY starts_at LIMIT 1", UUID.class, horario);
		reservaAna = idOf(send(post("/api/v1/classes/sessions/" + manana + "/reservations"), null, login("ana@ejemplo.com"))
				.andExpect(status().isCreated()));
		reservaBeto = idOf(send(post("/api/v1/classes/sessions/" + manana + "/reservations"), null,
				login("beto@ejemplo.com")).andExpect(status().isCreated()));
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

	private UUID member(UUID userId, UUID plan) {
		jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", userId, gerente, sedeSur);
		return jdbc.queryForObject("""
				INSERT INTO memberships (user_id, plan_id, sold_at_branch_id, plan_name_snapshot, price_cop_snapshot,
				                         plan_snapshot, start_date, end_date, origin, registered_by)
				VALUES (?, ?, ?, 'Mensual', 90000,
				        '{"branchAccess": "ALL_BRANCHES", "includesGroupClasses": true}'::jsonb, ?, ?, 'RECEPTION', ?)
				RETURNING id""", UUID.class, userId, plan, sedeSur, TODAY, TODAY.plusDays(29), gerente);
	}

	private String login(String email) throws Exception {
		String json = send(post("/api/v1/auth/login"), Map.of("email", email, "password", PASSWORD), null)
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("accessToken").asString();
	}

	private List<Map<String, Object>> notices(UUID userId) {
		return jdbc.queryForList("""
				SELECT n.type, n.title, n.body, n.data->>'reservationId' AS reservation,
				       (SELECT count(*) FROM notification_deliveries d WHERE d.notification_id = n.id) AS emails
				FROM notifications n WHERE n.user_id = ? ORDER BY n.created_at""", userId);
	}

	private Instant startsAt(UUID sessionId) {
		return jdbc.queryForObject("SELECT starts_at FROM class_sessions WHERE id = ?", Timestamp.class, sessionId)
				.toInstant();
	}

	// ---------------------------------------------------------------- cancelaciones

	@Test
	void cancelarUnaClaseAvisaACadaPersonaConReserva() throws Exception {
		send(post("/api/v1/admin/class-sessions/" + manana + "/cancel"), Map.of("reason", "El instructor está enfermo"),
				tokenGerente).andExpect(status().isOk());

		assertThat(notices(ana)).singleElement().satisfies(n -> {
			assertThat(n.get("type")).isEqualTo("CLASS_SESSION_CANCELLED");
			assertThat(n.get("title")).isEqualTo("Se canceló tu clase de Rumba Avisos");
			assertThat((String) n.get("body")).contains("a las 19:00 en Sede Sur Avisos fue cancelada")
					.endsWith("Motivo: El instructor está enfermo");
			assertThat(n.get("reservation")).isEqualTo(reservaAna.toString());
			// Cambios en clases: correo encendido por defecto.
			assertThat(((Number) n.get("emails")).intValue()).isEqualTo(1);
		});
		assertThat(notices(beto)).singleElement()
				.satisfies(n -> assertThat(n.get("reservation")).isEqualTo(reservaBeto.toString()));
		assertThat(notices(gerente)).isEmpty();
	}

	@Test
	void cancelarElHorarioCompletoAvisa() throws Exception {
		send(post("/api/v1/admin/class-schedules/" + horario + "/cancel"), Map.of("reason", "Ya no se dicta"),
				tokenGerente).andExpect(status().isOk());
		assertThat(notices(ana)).singleElement().satisfies(n -> {
			assertThat(n.get("type")).isEqualTo("CLASS_SESSION_CANCELLED");
			assertThat((String) n.get("body")).endsWith("Motivo: Ya no se dicta");
		});
	}

	@Test
	void cerrarLaSedeAvisaALasPersonasConReserva() throws Exception {
		send(post("/api/v1/admin/branches/" + sedeSur + "/deactivate"), Map.of("reason", "Remodelación"), tokenGerente)
				.andExpect(status().isOk());
		assertThat(notices(ana)).singleElement()
				.satisfies(n -> assertThat((String) n.get("body")).endsWith("Motivo: Remodelación"));
		assertThat(notices(beto)).hasSize(1);
	}

	@Test
	void anularLaMembresiaAvisaDeLasReservasCanceladas() throws Exception {
		send(post("/api/v1/staff/memberships/" + membresiaAna + "/cancel"), Map.of("reason", "Error de registro"),
				tokenGerente).andExpect(status().isOk());

		assertThat(notices(ana)).extracting(n -> n.get("type")).containsExactlyInAnyOrder("MEMBERSHIP_CANCELLED",
				"CLASS_BOOKINGS_CANCELLED");
		assertThat(notices(ana)).filteredOn(n -> "CLASS_BOOKINGS_CANCELLED".equals(n.get("type"))).singleElement()
				.satisfies(n -> assertThat((String) n.get("body"))
						.contains("se canceló 1 reserva de clase que ya no quedaba cubierta"));
		assertThat(notices(beto)).isEmpty();
	}

	// ---------------------------------------------------------------- recordatorio

	@Test
	void elRecordatorioLlegaUnaVezCuandoFaltanDosHoras() {
		Instant clase = startsAt(manana);
		// Beto reservo cuando ya faltaba menos de 2 horas: no recibe recordatorio.
		jdbc.update("UPDATE class_reservations SET created_at = ? WHERE id = ?",
				Timestamp.from(clase.minus(Duration.ofMinutes(30))), reservaBeto);

		assertThat(reminderService.remind(clase.minus(Duration.ofHours(3)))).isZero();
		assertThat(reminderService.remind(clase.minus(Duration.ofMinutes(110)))).isEqualTo(1);
		assertThat(reminderService.remind(clase.minus(Duration.ofMinutes(20)))).isZero();

		assertThat(notices(ana)).singleElement().satisfies(n -> {
			assertThat(n.get("type")).isEqualTo("CLASS_REMINDER");
			assertThat(n.get("title")).isEqualTo("Recordatorio: Rumba Avisos a las 19:00");
			assertThat((String) n.get("body")).contains("en Sede Sur Avisos")
					.contains("cancela tu reserva para liberar el cupo");
			// Recordatorios de clases: correo apagado por defecto.
			assertThat(((Number) n.get("emails")).intValue()).isZero();
		});
		assertThat(notices(beto)).isEmpty();
	}

	@Test
	void unaReservaCanceladaNoRecibeRecordatorio() throws Exception {
		send(post("/api/v1/admin/class-sessions/" + manana + "/cancel"), Map.of("reason", "Lluvia"), tokenGerente)
				.andExpect(status().isOk());
		assertThat(reminderService.remind(startsAt(manana).minus(Duration.ofHours(1)))).isZero();
	}

}
