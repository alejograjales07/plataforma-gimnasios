package co.gymplatform.memberships.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.TestcontainersConfiguration;
import tools.jackson.databind.json.JsonMapper;

/** Recordatorios de vencimiento de membresias (Tarea 10.4). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class MembershipReminderTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de recordatorios";

	private static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Bogota"));

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private MembershipReminderService reminderService;

	@Autowired
	private EntityManager entityManager;

	private MockMvc mockMvc;

	private UUID sede;
	private UUID plan;
	private UUID staff;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		sede = jdbc.queryForObject(
				"INSERT INTO branches (name, slug, status) VALUES ('Sede Avisos', 'sede-avisos', 'ACTIVE') RETURNING id",
				UUID.class);
		plan = jdbc.queryForObject("""
				INSERT INTO membership_plans (code, name, plan_type, duration_unit, duration_value, branch_access, price_cop)
				VALUES ('MENSUAL_AVISOS', 'Mensual Avisos', 'TIME_BASED', 'MONTHS', 1, 'HOME_BRANCH', 90000) RETURNING id""",
				UUID.class);
		staff = createUser("taquilla@ejemplo.com", "9950000000", "taquilla_1");
	}

	// ---------------------------------------------------------------- ayudas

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

	/** Persona vinculada con una membresia entre start y end (ambos incluidos). */
	private UUID member(String name, String document, LocalDate start, LocalDate end) throws Exception {
		UUID userId = createUser(name + "@ejemplo.com", document, name + "_1");
		jdbc.update("""
				INSERT INTO member_verifications (user_id, status, reviewed_by, reviewed_at, review_branch_id)
				VALUES (?, 'VERIFIED', ?, now(), ?)""", userId, staff, sede);
		membership(userId, start, end, null, false);
		return userId;
	}

	private void membership(UUID userId, LocalDate start, LocalDate end, Integer[] visits, boolean cancelled) {
		jdbc.update("""
				INSERT INTO memberships (user_id, plan_id, sold_at_branch_id, home_branch_id, plan_name_snapshot,
				                         price_cop_snapshot, plan_snapshot, start_date, end_date, visits_included,
				                         visits_used, origin, registered_by, cancelled_at, cancelled_by,
				                         cancellation_reason)
				VALUES (?, ?, ?, ?, 'Mensual', 90000, '{"branchAccess": "HOME_BRANCH"}'::jsonb, ?, ?, ?, ?,
				        'RECEPTION', ?, ?, ?, ?)""", userId, plan, sede, sede, start, end,
				visits == null ? null : visits[0], visits == null ? 0 : visits[1], staff,
				cancelled ? Timestamp.from(Instant.now()) : null, cancelled ? staff : null,
				cancelled ? "Error de registro" : null);
	}

	private List<Map<String, Object>> notices(UUID userId) {
		return jdbc.queryForList("SELECT type, title, body FROM notifications WHERE user_id = ? ORDER BY created_at",
				userId);
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void cadaPersonaRecibeElAvisoQueLeCorrespondeUnaSolaVez() throws Exception {
		UUID ana = member("ana", "9950000001", TODAY.minusDays(26), TODAY.plusDays(3));
		UUID carla = member("carla", "9950000002", TODAY.minusDays(28), TODAY.plusDays(1));
		UUID dani = member("dani", "9950000003", TODAY.minusDays(30), TODAY.minusDays(1));
		// Hugo debio recibir el aviso hace un dia (servidor apagado): lo recibe hoy con los dias reales.
		UUID hugo = member("hugo", "9950000004", TODAY.minusDays(27), TODAY.plusDays(2));

		int created = reminderService.remind(TODAY);

		assertThat(created).isEqualTo(4);
		assertThat(notices(ana)).singleElement().satisfies(n -> {
			assertThat(n.get("type")).isEqualTo("MEMBERSHIP_EXPIRING");
			assertThat(n.get("title")).isEqualTo("Tu membresía termina en 3 días");
			assertThat((String) n.get("body")).startsWith("Tu plan Mensual cubre hasta el ")
					.contains("Renuévalo en recepción");
		});
		assertThat(notices(carla)).singleElement()
				.satisfies(n -> assertThat(n.get("title")).isEqualTo("Tu membresía termina mañana"));
		assertThat(notices(dani)).singleElement().satisfies(n -> {
			assertThat(n.get("type")).isEqualTo("MEMBERSHIP_EXPIRED");
			assertThat(n.get("title")).isEqualTo("Tu membresía terminó ayer");
			assertThat((String) n.get("body")).doesNotContain("días de gracia");
		});
		assertThat(notices(hugo)).singleElement()
				.satisfies(n -> assertThat(n.get("title")).isEqualTo("Tu membresía termina en 2 días"));
		// Los avisos de membresia van tambien por correo (encendido por defecto).
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM notification_deliveries d JOIN notifications n ON n.id = d.notification_id
				WHERE n.user_id = ? AND d.status = 'PENDING'""", Integer.class, ana)).isEqualTo(1);

		// La tarea corre cada 15 minutos: no repite nada.
		assertThat(reminderService.remind(TODAY)).isZero();

		// Dos dias despues: Ana pasa al segundo aviso, a Hugo le queda hoy y Carla termino ayer.
		assertThat(reminderService.remind(TODAY.plusDays(2))).isEqualTo(3);
		assertThat(notices(ana)).extracting(n -> n.get("title")).containsExactly("Tu membresía termina en 3 días",
				"Tu membresía termina mañana");
		assertThat(notices(hugo)).extracting(n -> n.get("title")).containsExactly("Tu membresía termina en 2 días",
				"Tu membresía termina hoy");
		assertThat(notices(carla)).extracting(n -> n.get("title")).containsExactly("Tu membresía termina mañana",
				"Tu membresía terminó ayer");
		assertThat(notices(dani)).hasSize(1);
	}

	@Test
	void noSeAvisaAQuienRenovoNiAPasesCortosNiAnuladasNiTicketerasAgotadas() throws Exception {
		// Beto ya pago la renovacion.
		UUID beto = member("beto", "9950000011", TODAY.minusDays(26), TODAY.plusDays(3));
		membership(beto, TODAY.plusDays(4), TODAY.plusDays(33), null, false);
		// Eva compro un pase de un dia.
		UUID eva = member("eva", "9950000012", TODAY.plusDays(1), TODAY.plusDays(1));
		// Fabio tiene la membresia anulada.
		UUID fabio = createUser("fabio@ejemplo.com", "9950000013", "fabio_1");
		membership(fabio, TODAY.minusDays(26), TODAY.plusDays(3), null, true);
		// Gabi ya uso todas las entradas de su ticketera.
		UUID gabi = createUser("gabi@ejemplo.com", "9950000014", "gabi_1");
		membership(gabi, TODAY.minusDays(20), TODAY.plusDays(2), new Integer[] { 12, 12 }, false);
		// Ivan esta desactivado.
		UUID ivan = member("ivan", "9950000015", TODAY.minusDays(26), TODAY.plusDays(3));
		jdbc.update("UPDATE users SET status = 'DISABLED' WHERE id = ?", ivan);

		assertThat(reminderService.remind(TODAY)).isZero();
		for (UUID userId : List.of(beto, eva, fabio, gabi, ivan)) {
			assertThat(notices(userId)).isEmpty();
		}
	}

	@Test
	void lasReglasDelGimnasioCambianLosAvisos() throws Exception {
		// Segundo aviso apagado y 2 dias de gracia. Se guarda lo pendiente y se
		// vacia la memoria de JPA para que la configuracion se lea de nuevo.
		entityManager.flush();
		entityManager.clear();
		jdbc.update("""
				INSERT INTO gym_settings (id, name, grace_days, membership_reminder_first_days,
				                          membership_reminder_second_days)
				VALUES (1, 'Gimnasio Avisos', 2, 5, 0)
				ON CONFLICT (id) DO UPDATE SET grace_days = 2, membership_reminder_first_days = 5,
				                              membership_reminder_second_days = 0""");
		UUID ana = member("ana", "9950000021", TODAY.minusDays(25), TODAY.plusDays(5));
		UUID carla = member("carla", "9950000022", TODAY.minusDays(28), TODAY.plusDays(1));
		UUID dani = member("dani", "9950000023", TODAY.minusDays(30), TODAY.minusDays(1));
		// Beto termino hace 3 dias: se pone al dia, pero sus dias de gracia ya pasaron.
		UUID beto = member("beto", "9950000024", TODAY.minusDays(33), TODAY.minusDays(3));

		reminderService.remind(TODAY);

		assertThat(notices(ana)).singleElement()
				.satisfies(n -> assertThat(n.get("title")).isEqualTo("Tu membresía termina en 5 días"));
		// Sin segundo aviso, a Carla (falta 1 dia) le llega el primero con los dias reales.
		assertThat(notices(carla)).singleElement()
				.satisfies(n -> assertThat(n.get("title")).isEqualTo("Tu membresía termina mañana"));
		assertThat(notices(dani)).singleElement().satisfies(n -> assertThat((String) n.get("body"))
				.contains("Gracias a los días de gracia del gimnasio, puedes seguir entrando hasta el "
						+ MembershipNotices.format(TODAY.plusDays(1))));
		assertThat(notices(beto)).singleElement().satisfies(n -> {
			assertThat(n.get("title")).isEqualTo("Tu membresía terminó");
			assertThat((String) n.get("body")).doesNotContain("días de gracia");
		});
	}

	@Test
	void losRecordatoriosSoloSeCreanDesdeLasOchoDeLaManana() {
		assertThat(MembershipReminderService.isWithinHours(LocalTime.of(7, 59))).isFalse();
		assertThat(MembershipReminderService.isWithinHours(LocalTime.of(8, 0))).isTrue();
		assertThat(MembershipReminderService.isWithinHours(LocalTime.of(21, 30))).isTrue();
	}

}
