package co.gymplatform.social.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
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
import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.social.application.NewsService;
import co.gymplatform.social.domain.NewsSource;
import tools.jackson.databind.json.JsonMapper;

/** Noticias oficiales (Tarea 8.5). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class NewsTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de noticias";

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private NewsService newsService;

	@Autowired
	private GymSettingsQueryService gymSettingsQueryService;

	private MockMvc mockMvc;

	private UUID sedeCentro;
	private UUID sedeSur;
	private UUID plan;
	private UUID gerente;
	private UUID jefeSur;
	private String tokenGerente;
	private String tokenJefeSur;
	private String tokenAna;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sedeCentro = insertBranch("Sede Centro Noticias", "centro-noticias");
		sedeSur = insertBranch("Sede Sur Noticias", "sur-noticias");
		plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_N', 'Mensual Noticias', 'TIME_BASED', 'MONTHS', 1, 'HOME_BRANCH', 90000) RETURNING id""",
				UUID.class);
		gerente = createUser("gerente@ejemplo.com", "9500000001", "gerente_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code) VALUES (?, 'GYM_ADMIN')", gerente);
		jefeSur = createUser("jefatura@ejemplo.com", "9500000002", "jefatura_1");
		jdbc.update("INSERT INTO user_roles (user_id, role_code, branch_id) VALUES (?, 'BRANCH_ADMIN', ?)", jefeSur,
				sedeSur);
		// Ana tiene plan de UNA sede (Centro): igual debe ver todas las noticias.
		UUID ana = createUser("ana@ejemplo.com", "9500000003", "ana_1");
		makeActiveMember(ana, sedeCentro);
		createUser("beto@ejemplo.com", "9500000004", "beto_2");
		tokenGerente = login("gerente@ejemplo.com");
		tokenJefeSur = login("jefatura@ejemplo.com");
		tokenAna = login("ana@ejemplo.com");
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

	private void makeActiveMember(UUID userId, UUID homeBranch) {
		jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", userId, gerente, homeBranch);
		LocalDate today = LocalDate.now(ZoneId.of("America/Bogota"));
		jdbc.update("""
				INSERT INTO memberships (user_id, plan_id, sold_at_branch_id, home_branch_id, plan_name_snapshot,
				                         price_cop_snapshot, plan_snapshot, start_date, end_date, origin, registered_by)
				VALUES (?, ?, ?, ?, 'Mensual', 90000, '{"branchAccess": "HOME_BRANCH"}'::jsonb, ?, ?, 'RECEPTION', ?)""",
				userId, plan, homeBranch, homeBranch, today, today.plusDays(29), gerente);
	}

	private String login(String email) throws Exception {
		String json = postJson("/api/v1/auth/login", Map.of("email", email, "password", PASSWORD), null)
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("accessToken").asString();
	}

	private UUID insertBranch(String name, String slug) {
		return jdbc.queryForObject("INSERT INTO branches (name, slug, status) VALUES (?, ?, 'ACTIVE') RETURNING id",
				UUID.class, name, slug);
	}

	private Map<String, Object> news(String title, UUID branchId) {
		Map<String, Object> body = new HashMap<>();
		body.put("title", title);
		body.put("body", "Texto de la noticia");
		body.put("branchId", branchId);
		return body;
	}

	private String publish(Map<String, Object> body, String bearer) throws Exception {
		String json = postJson("/api/v1/admin/news", body, bearer).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(json).get("id").asString();
	}

	private ResultActions home(String bearer) throws Exception {
		return mockMvc.perform(get("/api/v1/news").header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer));
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void unaNoticiaFirmadaPorElGimnasioLaVenTodosLosMiembrosDeCualquierSede() throws Exception {
		postJson("/api/v1/admin/news", news("Nueva clase de rumba", sedeSur), tokenGerente)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.publisher").value(gymSettingsQueryService.gymName()))
				.andExpect(jsonPath("$.branchName").value("Sede Sur Noticias"));

		// Ana entrena en Centro, pero la noticia es general.
		home(tokenAna)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].title").value("Nueva clase de rumba"))
				.andExpect(jsonPath("$.items[0].likes").value(0))
				.andExpect(jsonPath("$.items[0].likedByMe").value(false))
				.andExpect(jsonPath("$.items[0].publishedBy").doesNotExist())
				.andExpect(jsonPath("$.nextCursor").isEmpty());
		assertThat(jdbc.queryForObject("SELECT published_by FROM news_posts", UUID.class)).isEqualTo(gerente);
	}

	@Test
	void unAdministradorDeSedePublicaPeroSoloEtiquetaSuSede() throws Exception {
		postJson("/api/v1/admin/news", news("Horario Sur", sedeSur), tokenJefeSur).andExpect(status().isCreated());
		postJson("/api/v1/admin/news", news("Aviso general", null), tokenJefeSur).andExpect(status().isCreated());

		postJson("/api/v1/admin/news", news("Horario Centro", sedeCentro), tokenJefeSur)
				.andExpect(status().isForbidden());
	}

	@Test
	void unMiembroNoPublicaYSinMembresiaNoSeVeElInicio() throws Exception {
		postJson("/api/v1/admin/news", news("Pirata", null), tokenAna).andExpect(status().isForbidden());

		// Beto nunca fue vinculado en recepcion: no entra a la comunidad.
		home(login("beto@ejemplo.com"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("MEMBER_NOT_LINKED"));
	}

	@Test
	void retirarExigeMotivoQuitaLaNoticiaDelInicioYQuedaAuditado() throws Exception {
		String id = publish(news("Promoción", null), tokenGerente);

		postJson("/api/v1/admin/news/" + id + "/withdraw", Map.of("reason", " "), tokenGerente)
				.andExpect(status().isBadRequest());
		postJson("/api/v1/admin/news/" + id + "/withdraw", Map.of("reason", "Se publicó con un error"), tokenGerente)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("WITHDRAWN"));

		home(tokenAna).andExpect(jsonPath("$.items.length()").value(0));
		postJson("/api/v1/admin/news/" + id + "/withdraw", Map.of("reason", "Otra vez"), tokenGerente)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("NEWS_ALREADY_WITHDRAWN"));
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM audit_logs WHERE action IN ('NEWS_PUBLISHED', 'NEWS_WITHDRAWN')", Integer.class))
				.isEqualTo(2);
	}

	@Test
	void unAdministradorDeSedeSoloRetiraSusPropiasNoticias() throws Exception {
		String delGerente = publish(news("Del gerente", null), tokenGerente);
		String propia = publish(news("Del jefe", null), tokenJefeSur);

		postJson("/api/v1/admin/news/" + delGerente + "/withdraw", Map.of("reason", "x"), tokenJefeSur)
				.andExpect(status().isForbidden());
		postJson("/api/v1/admin/news/" + propia + "/withdraw", Map.of("reason", "Error"), tokenJefeSur)
				.andExpect(status().isOk());
	}

	@Test
	void hayUnLimiteDe20NoticiasPorDiaPorCuenta() throws Exception {
		for (int i = 0; i < 20; i++) {
			jdbc.update("INSERT INTO news_posts (title, body, published_by) VALUES (?, 'x', ?)", "Noticia " + i, gerente);
		}

		postJson("/api/v1/admin/news", news("La 21", null), tokenGerente)
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("DAILY_LIMIT_REACHED"));
		// Otra cuenta con permiso no se ve afectada.
		postJson("/api/v1/admin/news", news("De otra cuenta", null), tokenJefeSur).andExpect(status().isCreated());
	}

	@Test
	void unaNoticiaAutomaticaNuncaSeDuplicaYSePuedeRetirar() {
		UUID clase = UUID.randomUUID();

		assertThat(newsService.publishSystemNews(NewsSource.CLASS_OPENED, clase, sedeCentro, "Nueva clase: Boxeo",
				"Miércoles 7 pm")).isTrue();
		assertThat(newsService.publishSystemNews(NewsSource.CLASS_OPENED, clase, sedeCentro, "Repetida", "x")).isFalse();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM news_posts WHERE source_ref = ?", Integer.class, clase))
				.isEqualTo(1);

		assertThat(newsService.withdrawSystemNews(NewsSource.CLASS_OPENED, clase, "Clase cancelada")).isTrue();
		assertThat(newsService.withdrawSystemNews(NewsSource.CLASS_OPENED, clase, "Clase cancelada")).isFalse();
	}

	@Test
	void elInicioSePaginaDe20En20SinRepetir() throws Exception {
		for (int i = 0; i < 25; i++) {
			jdbc.update("""
					INSERT INTO news_posts (title, body, published_by, created_at)
					VALUES (?, 'x', ?, now() - make_interval(mins => ?))""", "Noticia " + i, gerente, i);
		}

		String json = home(tokenAna)
				.andExpect(jsonPath("$.items.length()").value(20))
				.andExpect(jsonPath("$.items[0].title").value("Noticia 0"))
				.andReturn().getResponse().getContentAsString();
		String cursor = jsonMapper.readTree(json).get("nextCursor").asString();

		mockMvc.perform(get("/api/v1/news").param("cursor", cursor).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenAna))
				.andExpect(jsonPath("$.items.length()").value(5))
				.andExpect(jsonPath("$.items[0].title").value("Noticia 20"))
				.andExpect(jsonPath("$.nextCursor").isEmpty());
		mockMvc.perform(get("/api/v1/news").param("cursor", "basura").header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenAna))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_CURSOR"));
	}

	@Test
	void elTituloTieneUnLimiteDe120Caracteres() throws Exception {
		postJson("/api/v1/admin/news", news("x".repeat(121), null), tokenGerente)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("TEXT_TOO_LONG"));
	}

}
