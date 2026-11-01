package co.gymplatform.memberships.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.TestcontainersConfiguration;
import co.gymplatform.memberships.application.MembershipStatusService;
import co.gymplatform.memberships.domain.EffectiveStatus;
import co.gymplatform.shared.error.ForbiddenException;
import tools.jackson.databind.json.JsonMapper;

/** Estado efectivo visto por el cliente y restriccion "miembro activo" (Tarea 7.6). */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class MembershipStatusTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas del estado efectivo";

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private MembershipStatusService membershipStatusService;

	private MockMvc mockMvc;

	private LocalDate today;
	private UUID sedeCentro;
	private UUID sedeSur;
	private UUID plan;
	private UUID empleado;
	private UUID socio;
	private String token;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		today = LocalDate.now(ZoneId.of("America/Bogota"));
		sedeCentro = insertBranch("Sede Centro Estado", "centro-estado");
		sedeSur = insertBranch("Sede Sur Estado", "sur-estado");
		plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_E', 'Mensual Estado', 'TIME_BASED', 'MONTHS', 1, 'HOME_BRANCH', 90000) RETURNING id""",
				UUID.class);
		empleado = createUser("taquilla@ejemplo.com", "9200000001", "taquilla_1");
		socio = createUser("socio@ejemplo.com", "9200000002", "socio_1");
		token = login("socio@ejemplo.com");
	}

	// ---------------------------------------------------------------- ayudas

	private ResultActions post(String path, Object body) throws Exception {
		return mockMvc.perform(MockMvcRequestBuilders.post(path).contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(body)));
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
		post("/api/v1/auth/register", body).andExpect(status().isAccepted());
		jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = now() WHERE email = ?", email);
		return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
	}

	private String login(String email) throws Exception {
		String json = post("/api/v1/auth/login", Map.of("email", email, "password", PASSWORD))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("accessToken").asString();
	}

	private UUID insertBranch(String name, String slug) {
		return jdbc.queryForObject("INSERT INTO branches (name, slug, status) VALUES (?, ?, 'ACTIVE') RETURNING id",
				UUID.class, name, slug);
	}

	private void verifySocio() {
		jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", socio, empleado, sedeCentro);
	}

	/** Membresia mensual con sede del cliente = Centro, cargada directamente. */
	private void insertMembership(LocalDate start, LocalDate end) {
		jdbc.update("""
				INSERT INTO memberships (user_id, plan_id, sold_at_branch_id, home_branch_id, plan_name_snapshot,
				                         price_cop_snapshot, plan_snapshot, start_date, end_date, origin, registered_by)
				VALUES (?, ?, ?, ?, 'Mensual Estado', 90000,
				        '{"branchAccess": "HOME_BRANCH", "includesGroupClasses": true}'::jsonb, ?, ?, 'RECEPTION', ?)""",
				socio, plan, sedeCentro, sedeCentro, start, end, empleado);
	}

	private ResultActions myMembership() throws Exception {
		return mockMvc.perform(get("/api/v1/me/membership").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk());
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void unaCuentaSinVincularEstaPendiente() throws Exception {
		myMembership()
				.andExpect(jsonPath("$.status").value("PENDING_VERIFICATION"))
				.andExpect(jsonPath("$.today").value(today.toString()))
				.andExpect(jsonPath("$.current").isEmpty());
	}

	@Test
	void vinculadaYSinMembresiaNoTieneNinguna() throws Exception {
		verifySocio();
		myMembership().andExpect(jsonPath("$.status").value("NONE"));
	}

	@Test
	void conMembresiaVigenteMuestraVencimientoDiasRestantesYSedes() throws Exception {
		verifySocio();
		insertMembership(today.minusDays(5), today.plusDays(9));

		myMembership()
				.andExpect(jsonPath("$.status").value("ACTIVE"))
				.andExpect(jsonPath("$.current.planName").value("Mensual Estado"))
				.andExpect(jsonPath("$.current.endDate").value(today.plusDays(9).toString()))
				.andExpect(jsonPath("$.current.daysLeft").value(10))
				.andExpect(jsonPath("$.current.inGracePeriod").value(false))
				.andExpect(jsonPath("$.current.branchAccess").value("HOME_BRANCH"))
				.andExpect(jsonPath("$.current.branchIds[0]").value(sedeCentro.toString()))
				.andExpect(jsonPath("$.current.includesGroupClasses").value(true))
				.andExpect(jsonPath("$.paidThrough").value(today.plusDays(9).toString()));
	}

	@Test
	void unaMembresiaQueTerminoAyerEstaVencida() throws Exception {
		verifySocio();
		insertMembership(today.minusDays(30), today.minusDays(1));

		myMembership()
				.andExpect(jsonPath("$.status").value("EXPIRED"))
				.andExpect(jsonPath("$.current").isEmpty());
	}

	@Test
	void unaMembresiaQueEmpiezaDespuesEstaProgramada() throws Exception {
		verifySocio();
		insertMembership(today.plusDays(3), today.plusDays(32));

		myMembership()
				.andExpect(jsonPath("$.status").value("SCHEDULED"))
				.andExpect(jsonPath("$.next.startDate").value(today.plusDays(3).toString()));
	}

	@Test
	void laRestriccionDeMiembroActivoSeAplicaEnElBackendYPorSede() {
		assertThatThrownBy(() -> membershipStatusService.requireActiveMember(socio))
				.isInstanceOf(ForbiddenException.class)
				.hasFieldOrPropertyWithValue("code", "MEMBERSHIP_REQUIRED");

		verifySocio();
		insertMembership(today, today.plusDays(29));

		membershipStatusService.requireActiveMember(socio);
		membershipStatusService.requireActiveMemberAt(socio, sedeCentro);
		// Su plan es de una sede (Centro): no le da acceso a Sur.
		assertThatThrownBy(() -> membershipStatusService.requireActiveMemberAt(socio, sedeSur))
				.isInstanceOf(ForbiddenException.class)
				.hasFieldOrPropertyWithValue("code", "MEMBERSHIP_REQUIRED");
		assertThat(membershipStatusService.statusOf(socio)).isEqualTo(EffectiveStatus.ACTIVE);
	}

	@Test
	void sinSesionNoSeConsulta() throws Exception {
		mockMvc.perform(get("/api/v1/me/membership")).andExpect(status().isUnauthorized());
	}

}
