package co.gymplatform.gymmanagement.api;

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

/** Tablero de indicadores (Tarea 9.7). Datos ficticios; solo conteos. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class DashboardTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de tablero";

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
	private UUID plan;
	private String tokenGerente;
	private String tokenJefeSur;
	private String tokenRecepcion;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sedeSur = insertBranch("Sede Sur Tablero", "sur-tablero");
		sedeCentro = insertBranch("Sede Centro Tablero", "centro-tablero");
		gerente = createUser("gerente@ejemplo.com", "9991000001", "gerente_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code) VALUES (?, 'GYM_ADMIN')", gerente);
		UUID jefeSur = createUser("jefatura@ejemplo.com", "9991000002", "jefatura_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'BRANCH_ADMIN', ?)", jefeSur,
				sedeSur);
		UUID recepcion = createUser("mostrador@ejemplo.com", "9991000003", "mostrador_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'RECEPTIONIST', ?)", recepcion,
				sedeSur);
		tokenGerente = login("gerente@ejemplo.com");
		tokenJefeSur = login("jefatura@ejemplo.com");
		tokenRecepcion = login("mostrador@ejemplo.com");
		plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_TABLERO', 'Mensual Tablero', 'TIME_BASED', 'MONTHS', 1, 'HOME_BRANCH', 90000) RETURNING id""",
				UUID.class);

		// Sur: Ana activa; Beto activo y vence en 3 dias sin renovar. Centro: Carla activa.
		UUID ana = member("ana", sedeSur, TODAY.minusDays(5), TODAY.plusDays(24));
		UUID beto = member("beto", sedeSur, TODAY.minusDays(26), TODAY.plusDays(3));
		member("carla", sedeCentro, TODAY.minusDays(10), TODAY.plusDays(19));

		// Sur: una clase de Rumba que termino hace 2 dias, 4 cupos, 2 reservas (una asistio, otra no).
		UUID rumba = jdbc.queryForObject("INSERT INTO class_types (name) VALUES ('Rumba Tablero') RETURNING id",
				UUID.class);
		UUID horario = jdbc.queryForObject("""
				INSERT INTO class_schedules (class_type_id, branch_id, day_of_week, start_time, duration_minutes,
				                             capacity, valid_from, created_by)
				VALUES (?, ?, 1, '19:00', 60, 4, ?, ?) RETURNING id""", UUID.class, rumba, sedeSur, TODAY.minusDays(10),
				gerente);
		Instant inicio = NOW.minus(Duration.ofDays(2));
		UUID sesion = jdbc.queryForObject("""
				INSERT INTO class_sessions (schedule_id, class_type_id, branch_id, starts_at, ends_at, capacity,
				                            reserved_count)
				VALUES (?, ?, ?, ?, ?, 4, 2) RETURNING id""", UUID.class, horario, rumba, sedeSur, Timestamp.from(inicio),
				Timestamp.from(inicio.plus(Duration.ofHours(1))));
		attendance(sesion, ana, "ATTENDED");
		attendance(sesion, beto, "NO_SHOW");

		// Sur: una instructora aprobada con una clase personalizada realizada ayer.
		UUID profe = jdbc.queryForObject("""
				INSERT INTO users (email, password_hash, status) VALUES ('profe.tablero@ejemplo.com', 'hash-ficticio', 'ACTIVE')
				RETURNING id""", UUID.class);
		jdbc.update("INSERT INTO instructor_profiles (user_id, instructor_type) VALUES (?, 'EXTERNAL')", profe);
		jdbc.update("""
				INSERT INTO instructor_authorizations (instructor_user_id, branch_id, status, decided_by, decided_at)
				VALUES (?, ?, 'APPROVED', ?, now())""", profe, sedeSur, gerente);
		Instant ayer = NOW.minus(Duration.ofDays(1));
		UUID franja = jdbc.queryForObject("""
				INSERT INTO instructor_slots (instructor_user_id, branch_id, starts_at, ends_at, price_cop, status)
				VALUES (?, ?, ?, ?, 50000, 'BOOKED') RETURNING id""", UUID.class, profe, sedeSur, Timestamp.from(ayer),
				Timestamp.from(ayer.plus(Duration.ofHours(1))));
		jdbc.update("""
				INSERT INTO personal_bookings (slot_id, member_id, instructor_user_id, price_cop_snapshot, status,
				                               confirmed_at, outcome_at)
				VALUES (?, ?, ?, 50000, 'COMPLETED', now(), ?)""", franja, ana, profe,
				Timestamp.from(ayer.plus(Duration.ofHours(1))));
	}

	// ---------------------------------------------------------------- ayudas

	private ResultActions dashboard(String query, String bearer) throws Exception {
		return mockMvc.perform(get("/api/v1/admin/dashboard" + query).header(HttpHeaders.AUTHORIZATION,
				"Bearer " + bearer));
	}

	/** Miembro verificado (sin cuenta de acceso: basta la fila de usuario) con una membresia vendida hoy. */
	private UUID member(String name, UUID homeBranch, LocalDate start, LocalDate end) {
		UUID id = jdbc.queryForObject(
				"INSERT INTO users (email, password_hash, status) VALUES (?, 'hash-ficticio', 'ACTIVE') RETURNING id",
				UUID.class, name + ".tablero@ejemplo.com");
		jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", id, gerente, homeBranch);
		jdbc.update("""
				INSERT INTO memberships (user_id, plan_id, sold_at_branch_id, home_branch_id, plan_name_snapshot,
				                         price_cop_snapshot, plan_snapshot, start_date, end_date, origin, registered_by)
				VALUES (?, ?, ?, ?, 'Mensual', 90000, '{"branchAccess": "HOME_BRANCH"}'::jsonb, ?, ?, 'RECEPTION', ?)""",
				id, plan, homeBranch, homeBranch, start, end, gerente);
		return id;
	}

	private void attendance(UUID session, UUID user, String value) {
		jdbc.update("""
				INSERT INTO class_reservations (session_id, user_id, attendance, attendance_marked_by, attendance_marked_at)
				VALUES (?, ?, ?, ?, now())""", session, user, value, gerente);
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
		mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(body))).andExpect(status().isAccepted());
		jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = now() WHERE email = ?", email);
		return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
	}

	private String login(String email) throws Exception {
		String json = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("accessToken").asString();
	}

	private UUID insertBranch(String name, String slug) {
		return jdbc.queryForObject("INSERT INTO branches (name, slug, status) VALUES (?, ?, 'ACTIVE') RETURNING id",
				UUID.class, name, slug);
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void elAdministradorDeSedeVeLosIndicadoresDeSuSede() throws Exception {
		dashboard("?branchId=" + sedeSur, tokenJefeSur)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.branchName").value("Sede Sur Tablero"))
				.andExpect(jsonPath("$.to").value(TODAY.toString()))
				.andExpect(jsonPath("$.metrics.activeMembers").value(2))
				.andExpect(jsonPath("$.metrics.expiringSoon").value(1))
				.andExpect(jsonPath("$.metrics.salesLast30Days").value(2))
				.andExpect(jsonPath("$.metrics.salesRevenueCopLast30Days").value(180000))
				.andExpect(jsonPath("$.metrics.classOccupancyPercent").value(50.0))
				.andExpect(jsonPath("$.metrics.classAttendancePercent").value(50.0))
				.andExpect(jsonPath("$.metrics.topClasses[0].name").value("Rumba Tablero"))
				.andExpect(jsonPath("$.metrics.topClasses[0].reservations").value(2))
				.andExpect(jsonPath("$.metrics.personalClassesCompleted").value(1))
				.andExpect(jsonPath("$.metrics.approvedInstructors").value(1));
	}

	@Test
	void sinDatosDeClasesLosPorcentajesQuedanVacios() throws Exception {
		dashboard("?branchId=" + sedeCentro, tokenGerente)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.metrics.activeMembers").value(1))
				.andExpect(jsonPath("$.metrics.classOccupancyPercent").isEmpty())
				.andExpect(jsonPath("$.metrics.classAttendancePercent").isEmpty())
				.andExpect(jsonPath("$.metrics.topClasses.length()").value(0));
	}

	@Test
	void soloElAdministradorGeneralVeTodoElGimnasio() throws Exception {
		dashboard("", tokenGerente)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.branchName").isEmpty())
				.andExpect(jsonPath("$.metrics.activeMembers").value(3))
				.andExpect(jsonPath("$.metrics.salesLast30Days").value(3));

		dashboard("", tokenJefeSur).andExpect(status().isForbidden());
		dashboard("?branchId=" + sedeCentro, tokenJefeSur).andExpect(status().isForbidden());
		dashboard("?branchId=" + sedeSur, tokenRecepcion).andExpect(status().isForbidden());
		dashboard("?branchId=" + UUID.randomUUID(), tokenGerente).andExpect(status().isNotFound());
	}

}
