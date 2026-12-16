package co.gymplatform.social.api;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import tools.jackson.databind.json.JsonMapper;

/** Amistades y bloqueos (Tarea 8.4). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class FriendshipTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de amistades";

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	private MockMvc mockMvc;

	private UUID sede;
	private UUID plan;
	private UUID empleado;
	private String ana;
	private String beto;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sede = jdbc.queryForObject(
				"INSERT INTO branches (name, slug, status) VALUES ('Sede Amigos', 'sede-amigos', 'ACTIVE') RETURNING id",
				UUID.class);
		plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_A', 'Mensual Amigos', 'TIME_BASED', 'MONTHS', 1, 'ALL_BRANCHES', 90000) RETURNING id""",
				UUID.class);
		empleado = createUser("taquilla@ejemplo.com", "9400000001", "taquilla_1");
		makeActiveMember(createUser("ana@ejemplo.com", "9400000002", "ana_1"));
		makeActiveMember(createUser("beto@ejemplo.com", "9400000003", "beto_2"));
		ana = login("ana@ejemplo.com");
		beto = login("beto@ejemplo.com");
	}

	// ---------------------------------------------------------------- ayudas

	private ResultActions postJson(String path, Object body, String bearer) throws Exception {
		var request = MockMvcRequestBuilders.post(path).contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(body));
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
		postJson("/api/v1/auth/register", body, null).andExpect(status().isAccepted());
		jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = now() WHERE email = ?", email);
		return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
	}

	private void makeActiveMember(UUID userId) {
		jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", userId, empleado, sede);
		LocalDate today = LocalDate.now(ZoneId.of("America/Bogota"));
		jdbc.update("""
				INSERT INTO memberships (user_id, plan_id, sold_at_branch_id, plan_name_snapshot, price_cop_snapshot,
				                         plan_snapshot, start_date, end_date, origin, registered_by)
				VALUES (?, ?, ?, 'Mensual', 90000, '{"branchAccess": "ALL_BRANCHES"}'::jsonb, ?, ?, 'RECEPTION', ?)""",
				userId, plan, sede, today, today.plusDays(29), empleado);
	}

	private String login(String email) throws Exception {
		String json = postJson("/api/v1/auth/login", Map.of("email", email, "password", PASSWORD), null)
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("accessToken").asString();
	}

	private ResultActions invite(String alias, String bearer) throws Exception {
		return postJson("/api/v1/friend-requests", Map.of("alias", alias), bearer);
	}

	private ResultActions getAs(String path, String bearer) throws Exception {
		return mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer));
	}

	private ResultActions deleteAs(String path, String bearer) throws Exception {
		return mockMvc.perform(delete(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer));
	}

	private void beFriends() throws Exception {
		invite("beto_2", ana).andExpect(status().isCreated());
		postJson("/api/v1/friend-requests/ana_1/accept", Map.of(), beto).andExpect(status().isOk());
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void enviarYAceptarUnaSolicitud() throws Exception {
		invite("BETO_2", ana)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.relationship").value("REQUEST_SENT"));
		getAs("/api/v1/friend-requests/sent", ana).andExpect(jsonPath("$[0].alias").value("beto_2"));
		getAs("/api/v1/friend-requests/received", beto).andExpect(jsonPath("$[0].alias").value("ana_1"));

		postJson("/api/v1/friend-requests/ana_1/accept", Map.of(), beto)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.relationship").value("FRIENDS"));

		getAs("/api/v1/me/friends", ana).andExpect(jsonPath("$[0].alias").value("beto_2"));
		getAs("/api/v1/me/friends", beto).andExpect(jsonPath("$[0].alias").value("ana_1"));
		getAs("/api/v1/members/beto_2", ana).andExpect(jsonPath("$.relationship").value("FRIENDS"));
		getAs("/api/v1/friend-requests/received", beto).andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void siAmbosSeInvitanQuedanAmigos() throws Exception {
		invite("beto_2", ana).andExpect(status().isCreated());

		invite("ana_1", beto)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.relationship").value("FRIENDS"));
	}

	@Test
	void noSeRepitenSolicitudesNiAmistades() throws Exception {
		invite("beto_2", ana).andExpect(status().isCreated());
		invite("beto_2", ana).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("REQUEST_ALREADY_SENT"));

		postJson("/api/v1/friend-requests/ana_1/accept", Map.of(), beto).andExpect(status().isOk());
		invite("beto_2", ana).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ALREADY_FRIENDS"));
		invite("ana_1", ana).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("SELF_FRIENDSHIP"));
	}

	@Test
	void rechazarYCancelarBorranLaSolicitud() throws Exception {
		invite("beto_2", ana).andExpect(status().isCreated());
		postJson("/api/v1/friend-requests/ana_1/reject", Map.of(), beto).andExpect(status().isNoContent());
		getAs("/api/v1/members/beto_2", ana).andExpect(jsonPath("$.relationship").value("NONE"));

		// Se puede volver a invitar, y quien invita puede cancelar.
		invite("beto_2", ana).andExpect(status().isCreated());
		deleteAs("/api/v1/friend-requests/beto_2", ana).andExpect(status().isNoContent());
		getAs("/api/v1/friend-requests/received", beto).andExpect(jsonPath("$.length()").value(0));

		postJson("/api/v1/friend-requests/ana_1/reject", Map.of(), beto)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("REQUEST_NOT_FOUND"));
	}

	@Test
	void eliminarUnaAmistad() throws Exception {
		beFriends();

		deleteAs("/api/v1/me/friends/beto_2", ana).andExpect(status().isNoContent());

		getAs("/api/v1/me/friends", beto).andExpect(jsonPath("$.length()").value(0));
		deleteAs("/api/v1/me/friends/beto_2", ana)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FRIENDS"));
	}

	@Test
	void bloquearCortaLaAmistadYElBloqueadoDejaDeVerALaPersona() throws Exception {
		beFriends();

		mockMvc.perform(put("/api/v1/me/blocks/beto_2").header(HttpHeaders.AUTHORIZATION, "Bearer " + ana))
				.andExpect(status().isNoContent());

		getAs("/api/v1/me/friends", ana).andExpect(jsonPath("$.length()").value(0));
		getAs("/api/v1/me/blocks", ana).andExpect(jsonPath("$[0].alias").value("beto_2"));
		// Para Beto, Ana "no existe".
		getAs("/api/v1/members/ana_1", beto).andExpect(status().isNotFound());
		invite("ana_1", beto).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"));

		deleteAs("/api/v1/me/blocks/beto_2", ana).andExpect(status().isNoContent());
		invite("ana_1", beto).andExpect(status().isCreated());
	}

	@Test
	void noSeInvitaACuentasSinVincularNiEntraQuienNoEstaVinculado() throws Exception {
		createUser("pendiente@ejemplo.com", "9400000004", "pendiente_1");
		invite("pendiente_1", ana).andExpect(status().isNotFound());

		String sinVincular = login("taquilla@ejemplo.com");
		invite("ana_1", sinVincular).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("MEMBER_NOT_LINKED"));
		getAs("/api/v1/me/friends", sinVincular).andExpect(status().isForbidden());
	}

}
