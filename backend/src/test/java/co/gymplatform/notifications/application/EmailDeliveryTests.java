package co.gymplatform.notifications.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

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

import co.gymplatform.RecordingEmailSender;
import co.gymplatform.TestcontainersConfiguration;
import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.notifications.application.EmailDeliveryService.DeliveryRun;
import co.gymplatform.notifications.domain.NotificationCategory;
import tools.jackson.databind.json.JsonMapper;

/** Envio de los correos pendientes con reintentos (Tarea 10.3). Datos ficticios. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class EmailDeliveryTests {

	/** No contiene la parte local de ningun correo ni ningun alias de estas pruebas. */
	private static final String PASSWORD = "frase larga para pruebas de cartero";

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private Notifier notifier;

	@Autowired
	private EmailDeliveryService deliveryService;

	@Autowired
	private GymSettingsQueryService gymSettings;

	@Autowired
	private RecordingEmailSender emails;

	private MockMvc mockMvc;

	private UUID ana;
	private UUID beto;

	@BeforeEach
	void setUp() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		emails.clear();
		ana = createUser("ana@ejemplo.com", "9960000001", "ana_1", true);
		// Beto se registro pero no ha verificado su correo.
		beto = createUser("beto@ejemplo.com", "9960000002", "beto_2", false);
		emails.clear(); // el correo de verificacion del registro no cuenta
	}

	private UUID createUser(String email, String document, String alias, boolean verified) throws Exception {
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
		if (verified) {
			jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = now() WHERE email = ?", email);
		}
		return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
	}

	private UUID notifyMembership(UUID userId, String title) {
		notifier.notify(Notice.of(userId, NotificationCategory.MEMBERSHIP, "TEST", title,
				"Tu plan vence el 2 de diciembre de 2026.", null));
		return jdbc.queryForObject("""
				SELECT d.id FROM notification_deliveries d JOIN notifications n ON n.id = d.notification_id
				WHERE n.user_id = ? AND n.title = ?""", UUID.class, userId, title);
	}

	private Map<String, Object> delivery(UUID id) {
		return jdbc.queryForMap("SELECT * FROM notification_deliveries WHERE id = ?", id);
	}

	/** Simula que ya paso la espera del reintento. */
	private void makeDue(UUID deliveryId) {
		jdbc.update("UPDATE notification_deliveries SET next_attempt_at = now() - interval '1 second' WHERE id = ?",
				deliveryId);
	}

	// ---------------------------------------------------------------- pruebas

	@Test
	void unCorreoPendienteSeEnviaUnaSolaVezYFirmaElGimnasio() {
		UUID id = notifyMembership(ana, "Tu membresía vence pronto");

		DeliveryRun run = deliveryService.sendDue();

		assertThat(run.sent()).isEqualTo(1);
		assertThat(emails.sentTo("ana@ejemplo.com")).singleElement().satisfies(mail -> {
			assertThat(mail.subject()).isEqualTo("Tu membresía vence pronto");
			assertThat(mail.body()).contains("Tu plan vence el 2 de diciembre de 2026.")
					.contains(gymSettings.gymName())
					.contains("avisos de membresía por correo");
		});
		Map<String, Object> row = delivery(id);
		assertThat(row.get("status")).isEqualTo("SENT");
		assertThat(((Number) row.get("attempts")).intValue()).isEqualTo(1);
		assertThat(row.get("sent_at")).isNotNull();
		assertThat(row.get("next_attempt_at")).isNull();

		// Una segunda pasada no lo repite.
		assertThat(deliveryService.sendDue().total()).isZero();
		assertThat(emails.sent()).hasSize(1);
	}

	@Test
	void noSeEnviaACuentasSinVerificarNiAQuienApagoElCorreo() {
		UUID sinVerificar = notifyMembership(beto, "Aviso para Beto");
		UUID apagado = notifyMembership(ana, "Aviso para Ana");
		// Ana apaga el correo de membresias despues de creado el aviso, pero antes del envio.
		jdbc.update("""
				INSERT INTO notification_preferences (user_id, category, email_enabled)
				VALUES (?, 'MEMBERSHIP', false)""", ana);

		DeliveryRun run = deliveryService.sendDue();

		assertThat(run.skipped()).isEqualTo(2);
		assertThat(emails.sent()).isEmpty();
		assertThat(delivery(sinVerificar)).containsEntry("status", "SKIPPED")
				.containsEntry("last_error", "ACCOUNT_NOT_ELIGIBLE");
		assertThat(delivery(apagado)).containsEntry("status", "SKIPPED").containsEntry("last_error", "EMAIL_DISABLED");
		// El aviso sigue en la bandeja: solo se omitio el correo.
		assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ?", Integer.class, ana))
				.isEqualTo(1);
	}

	@Test
	void siElCorreoFallaSeReintentaConEsperaCrecienteYLuegoSeMarcaFallido() {
		emails.failNext(100);
		UUID id = notifyMembership(ana, "Aviso que no sale");

		Instant before = Instant.now();
		assertThat(deliveryService.sendDue().retried()).isEqualTo(1);
		Map<String, Object> row = delivery(id);
		assertThat(row.get("status")).isEqualTo("PENDING");
		assertThat(row.get("last_error")).isEqualTo("IllegalStateException");
		Instant next = ((Timestamp) row.get("next_attempt_at")).toInstant();
		assertThat(Duration.between(before, next)).isBetween(Duration.ofSeconds(50), Duration.ofSeconds(70));

		// Antes de que pase la espera, no se vuelve a intentar.
		assertThat(deliveryService.sendDue().total()).isZero();

		// Segundo intento: espera de 5 minutos.
		makeDue(id);
		before = Instant.now();
		deliveryService.sendDue();
		next = ((Timestamp) delivery(id).get("next_attempt_at")).toInstant();
		assertThat(Duration.between(before, next)).isBetween(Duration.ofMinutes(4), Duration.ofMinutes(6));

		// Intentos 3 a 6: el sexto fallo lo marca como fallido.
		for (int attempt = 3; attempt <= EmailDeliveryService.MAX_ATTEMPTS; attempt++) {
			makeDue(id);
			deliveryService.sendDue();
		}
		row = delivery(id);
		assertThat(row.get("status")).isEqualTo("FAILED");
		assertThat(((Number) row.get("attempts")).intValue()).isEqualTo(6);
		assertThat(row.get("next_attempt_at")).isNull();
		assertThat(emails.sent()).isEmpty();

		// Cuando el servidor de correo vuelve, los avisos nuevos salen normalmente.
		emails.failNext(0);
		notifyMembership(ana, "Aviso que sí sale");
		assertThat(deliveryService.sendDue().sent()).isEqualTo(1);
	}

	@Test
	void unCorreoQueFallaUnaVezSaleEnElReintento() {
		emails.failNext(1);
		UUID id = notifyMembership(ana, "Aviso con reintento");

		deliveryService.sendDue();
		makeDue(id);
		deliveryService.sendDue();

		assertThat(delivery(id)).containsEntry("status", "SENT").containsEntry("last_error", null);
		assertThat(((Number) delivery(id).get("attempts")).intValue()).isEqualTo(2);
		assertThat(emails.sentTo("ana@ejemplo.com")).hasSize(1);
	}

}
