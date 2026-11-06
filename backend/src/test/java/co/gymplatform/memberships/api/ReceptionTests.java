package co.gymplatform.memberships.api;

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
import tools.jackson.databind.json.JsonMapper;

/** Recepcion: miembros por vencer y ficha del miembro (Tarea 9.5). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class ReceptionTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de mostrador";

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
	private UUID ana;
	private String tokenRecepcion;
	private String tokenJefeCentro;
	private String tokenAna;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sedeSur = insertBranch("Sede Sur Recepcion", "sur-recepcion");
		sedeCentro = insertBranch("Sede Centro Recepcion", "centro-recepcion");
		gerente = createUser("gerente@ejemplo.com", "9980000001", "gerente_1", null);
		jdbc.update("INSERT INTO user_roles (user_id, role_code) VALUES (?, 'GYM_ADMIN')", gerente);
		UUID recepcion = createUser("recepcion@ejemplo.com", "9980000002", "recepcion_1", null);
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'RECEPTIONIST', ?)", recepcion,
				sedeSur);
		UUID jefeCentro = createUser("jefatura@ejemplo.com", "9980000003", "jefatura_1", null);
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'BRANCH_ADMIN', ?)", jefeCentro,
				sedeCentro);
		plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_RECEPCION', 'Mensual Recepcion', 'TIME_BASED', 'MONTHS', 1, 'HOME_BRANCH', 90000) RETURNING id""",
				UUID.class);

		// Ana (Sur) vence en 3 dias y no ha renovado: debe aparecer.
		ana = createUser("ana@ejemplo.com", "9980000004", "ana_1", "+573000000001");
		member(ana, sedeSur, TODAY.minusDays(26), TODAY.plusDays(3), false);
		// Beto (Sur) vence en 3 dias pero ya pago la renovacion: no aparece.
		UUID beto = createUser("beto@ejemplo.com", "9980000005", "beto_2", null);
		member(beto, sedeSur, TODAY.minusDays(26), TODAY.plusDays(3), false);
		membership(beto, sedeSur, TODAY.plusDays(4), TODAY.plusDays(33), false);
		// Carla (Sur) vence en 20 dias: solo aparece si se consulta un rango mayor.
		UUID carla = createUser("carla@ejemplo.com", "9980000006", "carla_3", null);
		member(carla, sedeSur, TODAY.minusDays(9), TODAY.plusDays(20), false);
		// Dani es de Centro; Eva (Sur) tiene la membresia anulada.
		UUID dani = createUser("dani@ejemplo.com", "9980000007", "dani_4", null);
		member(dani, sedeCentro, TODAY.minusDays(27), TODAY.plusDays(2), false);
		UUID eva = createUser("eva@ejemplo.com", "9980000008", "eva_5", null);
		member(eva, sedeSur, TODAY.minusDays(25), TODAY.plusDays(4), true);

		tokenRecepcion = login("recepcion@ejemplo.com");
		tokenJefeCentro = login("jefatura@ejemplo.com");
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

	private UUID createUser(String email, String document, String alias, String phone) throws Exception {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("email", email);
		body.put("password", PASSWORD);
		body.put("firstNames", "Persona");
		body.put("lastNames", "Prueba");
		body.put("documentType", "CC");
		body.put("documentNumber", document);
		body.put("birthDate", LocalDate.now().minusYears(30).toString());
		body.put("phone", phone);
		body.put("alias", alias);
		body.put("acceptedPolicyVersion", "2026-10");
		send(post("/api/v1/auth/register"), body, null).andExpect(status().isAccepted());
		jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = now() WHERE email = ?", email);
		return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
	}

	private void member(UUID userId, UUID homeBranch, LocalDate start, LocalDate end, boolean cancelled) {
		jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", userId, gerente, homeBranch);
		membership(userId, homeBranch, start, end, cancelled);
	}

	private void membership(UUID userId, UUID homeBranch, LocalDate start, LocalDate end, boolean cancelled) {
		jdbc.update("""
				INSERT INTO memberships (user_id, plan_id, sold_at_branch_id, home_branch_id, plan_name_snapshot,
				                         price_cop_snapshot, plan_snapshot, start_date, end_date, origin, registered_by,
				                         cancelled_at, cancelled_by, cancellation_reason)
				VALUES (?, ?, ?, ?, 'Mensual', 90000,
				        '{"branchAccess": "HOME_BRANCH", "includesGroupClasses": true}'::jsonb, ?, ?, 'RECEPTION', ?,
				        ?, ?, ?)""", userId, plan, homeBranch, homeBranch, start, end, gerente,
				cancelled ? Timestamp.from(Instant.now()) : null, cancelled ? gerente : null,
				cancelled ? "Error de registro" : null);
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

	// ---------------------------------------------------------------- por vencer

	@Test
	void recepcionVeQuienVenceProntoSinRenovacionYConSuTelefono() throws Exception {
		send(get("/api/v1/staff/memberships/expiring?branchId=" + sedeSur), null, tokenRecepcion)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].alias").value("ana_1"))
				.andExpect(jsonPath("$[0].fullName").value("Persona Prueba"))
				.andExpect(jsonPath("$[0].phone").value("+573000000001"))
				.andExpect(jsonPath("$[0].planName").value("Mensual"))
				.andExpect(jsonPath("$[0].endDate").value(TODAY.plusDays(3).toString()))
				.andExpect(jsonPath("$[0].daysLeft").value(4))
				.andExpect(jsonPath("$[0].documentNumber").doesNotExist());

		send(get("/api/v1/staff/memberships/expiring?branchId=" + sedeSur + "&days=30"), null, tokenRecepcion)
				.andExpect(jsonPath("$.length()").value(2))
				.andExpect(jsonPath("$[0].alias").value("ana_1"))
				.andExpect(jsonPath("$[1].alias").value("carla_3"));
	}

	@Test
	void laListaPorVencerSoloLaVeElPersonalDeLaSede() throws Exception {
		send(get("/api/v1/staff/memberships/expiring?branchId=" + sedeSur), null, tokenJefeCentro)
				.andExpect(status().isForbidden());
		send(get("/api/v1/staff/memberships/expiring?branchId=" + sedeSur), null, tokenAna)
				.andExpect(status().isForbidden());
		send(get("/api/v1/staff/memberships/expiring?branchId=" + sedeSur + "&days=0"), null, tokenRecepcion)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("DAYS_OUT_OF_RANGE"));
	}

	// ---------------------------------------------------------------- ficha

	@Test
	void laFichaMuestraMembresiaProximasClasesYAsistenciaSinDocumento() throws Exception {
		UUID tipo = jdbc.queryForObject("INSERT INTO class_types (name) VALUES ('Rumba Recepcion') RETURNING id",
				UUID.class);
		UUID horario = jdbc.queryForObject("""
				INSERT INTO class_schedules (class_type_id, branch_id, day_of_week, start_time, duration_minutes,
				                             capacity, valid_from, created_by)
				VALUES (?, ?, 1, '19:00', 60, 10, ?, ?) RETURNING id""", UUID.class, tipo, sedeSur, TODAY, gerente);
		UUID futura = session(horario, tipo, NOW.plus(Duration.ofDays(1)));
		UUID pasada = session(horario, tipo, NOW.minus(Duration.ofDays(2)));
		jdbc.update("INSERT INTO class_reservations (session_id, user_id) VALUES (?, ?)", futura, ana);
		jdbc.update("""
				INSERT INTO class_reservations (session_id, user_id, attendance, attendance_marked_by, attendance_marked_at)
				VALUES (?, ?, 'ATTENDED', ?, now())""", pasada, ana, gerente);

		send(get("/api/v1/staff/members/" + ana + "/summary?branchId=" + sedeSur), null, tokenRecepcion)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.alias").value("ana_1"))
				.andExpect(jsonPath("$.phone").value("+573000000001"))
				.andExpect(jsonPath("$.verificationStatus").value("VERIFIED"))
				.andExpect(jsonPath("$.membership.status").value("ACTIVE"))
				.andExpect(jsonPath("$.activity.upcoming.length()").value(1))
				.andExpect(jsonPath("$.activity.upcoming[0].kind").value("GROUP"))
				.andExpect(jsonPath("$.activity.upcoming[0].title").value("Rumba Recepcion"))
				.andExpect(jsonPath("$.activity.upcoming[0].startTime").exists())
				.andExpect(jsonPath("$.activity.attendance.groupAttended").value(1))
				.andExpect(jsonPath("$.documentNumber").doesNotExist());
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM audit_logs WHERE action = 'MEMBER_SUMMARY_VIEWED' AND entity_id = ?", Integer.class,
				ana)).isEqualTo(1);

		send(get("/api/v1/staff/members/" + ana + "/summary?branchId=" + sedeSur), null, tokenJefeCentro)
				.andExpect(status().isForbidden());
		send(get("/api/v1/staff/members/" + UUID.randomUUID() + "/summary?branchId=" + sedeSur), null, tokenRecepcion)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"));
	}

	private UUID session(UUID schedule, UUID type, Instant startsAt) {
		return jdbc.queryForObject("""
				INSERT INTO class_sessions (schedule_id, class_type_id, branch_id, starts_at, ends_at, capacity)
				VALUES (?, ?, ?, ?, ?, 10) RETURNING id""", UUID.class, schedule, type, sedeSur, Timestamp.from(startsAt),
				Timestamp.from(startsAt.plus(Duration.ofHours(1))));
	}

}
