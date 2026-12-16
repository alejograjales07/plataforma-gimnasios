package co.gymplatform.social.api;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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

/** Perfiles y busqueda de miembros (Tarea 8.3). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class MemberDirectoryTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas del directorio";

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
	private UUID socio;
	private UUID socia;
	private String token;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sede = jdbc.queryForObject(
				"INSERT INTO branches (name, slug, status) VALUES ('Sede Directorio', 'sede-directorio', 'ACTIVE') RETURNING id",
				UUID.class);
		plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_D', 'Mensual Directorio', 'TIME_BASED', 'MONTHS', 1, 'ALL_BRANCHES', 90000) RETURNING id""",
				UUID.class);
		empleado = createUser("taquilla@ejemplo.com", "9300000001", "taquilla_1");
		socio = createUser("socio@ejemplo.com", "9300000002", "socio_1");
		socia = createUser("socia@ejemplo.com", "9300000003", "socia_2");
		makeActiveMember(socio);
		verify(socia);
		token = login("socio@ejemplo.com");
	}

	// ---------------------------------------------------------------- ayudas

	private ResultActions postJson(String path, Object body) throws Exception {
		return mockMvc.perform(MockMvcRequestBuilders.post(path).contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(body)));
	}

	private UUID createUser(String email, String document, String alias) throws Exception {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("email", email);
		body.put("password", PASSWORD);
		body.put("firstNames", "Nombre Privado");
		body.put("lastNames", "Apellido Privado");
		body.put("documentType", "CC");
		body.put("documentNumber", document);
		body.put("birthDate", LocalDate.now().minusYears(30).toString());
		body.put("alias", alias);
		body.put("acceptedPolicyVersion", "2026-10");
		postJson("/api/v1/auth/register", body).andExpect(status().isAccepted());
		jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = now() WHERE email = ?", email);
		return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
	}

	private void verify(UUID userId) {
		jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", userId, empleado, sede);
	}

	private void makeActiveMember(UUID userId) {
		verify(userId);
		LocalDate today = LocalDate.now(ZoneId.of("America/Bogota"));
		jdbc.update("""
				INSERT INTO memberships (user_id, plan_id, sold_at_branch_id, plan_name_snapshot, price_cop_snapshot,
				                         plan_snapshot, start_date, end_date, origin, registered_by)
				VALUES (?, ?, ?, 'Mensual', 90000, '{"branchAccess": "ALL_BRANCHES"}'::jsonb, ?, ?, 'RECEPTION', ?)""",
				userId, plan, sede, today, today.plusDays(29), empleado);
	}

	private String login(String email) throws Exception {
		String json = postJson("/api/v1/auth/login", Map.of("email", email, "password", PASSWORD))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("accessToken").asString();
	}

	private ResultActions getAs(String path, String bearer) throws Exception {
		return mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer));
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void unMiembroActivoVeElPerfilDeOtroSoloConAliasYBiografia() throws Exception {
		// La biografia se cambia por la API (no por SQL): el perfil ya esta en la
		// memoria de Hibernate desde el registro, dentro de esta misma transaccion.
		mockMvc.perform(patch("/api/v1/me/profile").header(HttpHeaders.AUTHORIZATION, "Bearer " + login("socia@ejemplo.com"))
				.contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(Map.of("bio", "Me gusta el spinning"))))
				.andExpect(status().isOk());

		getAs("/api/v1/members/SOCIA_2", token)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.alias").value("socia_2"))
				.andExpect(jsonPath("$.bio").value("Me gusta el spinning"))
				.andExpect(jsonPath("$.relationship").value("NONE"))
				.andExpect(jsonPath("$.firstNames").doesNotExist())
				.andExpect(jsonPath("$.email").doesNotExist())
				.andExpect(jsonPath("$.userId").doesNotExist());
	}

	@Test
	void laRelacionMuestraAmistadYSolicitudesPendientes() throws Exception {
		jdbc.update("INSERT INTO friendships (requester_id, addressee_id) VALUES (?, ?)", socio, socia);
		getAs("/api/v1/members/socia_2", token).andExpect(jsonPath("$.relationship").value("REQUEST_SENT"));

		jdbc.update("UPDATE friendships SET status = 'ACCEPTED', responded_at = now()");
		getAs("/api/v1/members/socia_2", token).andExpect(jsonPath("$.relationship").value("FRIENDS"));
		getAs("/api/v1/members/socio_1", token).andExpect(jsonPath("$.relationship").value("SELF"));
	}

	@Test
	void conUnBloqueoElPerfilNoExisteEnNingunaDireccion() throws Exception {
		jdbc.update("INSERT INTO user_blocks (blocker_id, blocked_id) VALUES (?, ?)", socia, socio);

		getAs("/api/v1/members/socia_2", token)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"));
		getAs("/api/v1/members?aliasPrefix=soc", token).andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void unaCuentaSinVincularOInexistenteNoAparece() throws Exception {
		createUser("pendiente@ejemplo.com", "9300000004", "pendiente_1");

		getAs("/api/v1/members/pendiente_1", token).andExpect(status().isNotFound());
		getAs("/api/v1/members/nadie_99", token).andExpect(status().isNotFound());
	}

	@Test
	void sinMembresiaVigenteSeEntraALaComunidadSalvoQueElGimnasioLoExija() throws Exception {
		// Socia esta vinculada pero no tiene membresia (Diseno 10, seccion 9).
		String sinMembresia = login("socia@ejemplo.com");
		getAs("/api/v1/members/socio_1", sinMembresia).andExpect(status().isOk());
		getAs("/api/v1/members?aliasPrefix=soc", sinMembresia).andExpect(status().isOk());

		// Cuando el gimnasio enciende el interruptor, vuelve a exigirse la membresia vigente.
		jdbc.update("""
				INSERT INTO gym_settings (id, name, community_requires_active_membership)
				VALUES (1, 'Gimnasio Directorio', true)
				ON CONFLICT (id) DO UPDATE SET community_requires_active_membership = true""");
		getAs("/api/v1/members/socio_1", sinMembresia)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("MEMBERSHIP_REQUIRED"));
		getAs("/api/v1/members?aliasPrefix=soc", sinMembresia).andExpect(status().isForbidden());
		getAs("/api/v1/members/socia_2", token).andExpect(status().isOk());
	}

	@Test
	void laBusquedaPorPrefijoSoloDevuelveAliasDeCuentasVinculadas() throws Exception {
		UUID anaGuion = createUser("ana.guion@ejemplo.com", "9300000005", "ana_1");
		UUID anaEquis = createUser("ana.equis@ejemplo.com", "9300000006", "anax1");
		verify(anaGuion);
		verify(anaEquis);
		createUser("pendiente@ejemplo.com", "9300000004", "socio_pendiente");

		getAs("/api/v1/members?aliasPrefix=soc", token)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].alias").value("socia_2"));
		// "_" se busca literalmente: "ana_" no encuentra "anax1".
		getAs("/api/v1/members?aliasPrefix=ana_", token)
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].alias").value("ana_1"));
		getAs("/api/v1/members?aliasPrefix=so", token)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_ALIAS_PREFIX"));
	}

	@Test
	void cadaPersonaEditaSuBiografiaComoTextoPlano() throws Exception {
		mockMvc.perform(patch("/api/v1/me/profile").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(Map.of("bio", "  Entreno de mañana\u0000  "))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.bio").value("Entreno de mañana"));

		mockMvc.perform(patch("/api/v1/me/profile").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(Map.of("bio", "x".repeat(301)))))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("BIO_TOO_LONG"));
	}

}
