package co.gymplatform.gymmanagement.application;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.domain.GymRules;
import co.gymplatform.gymmanagement.domain.GymSettings;
import co.gymplatform.gymmanagement.domain.Permissions;
import co.gymplatform.gymmanagement.infrastructure.GymSettingsRepository;
import co.gymplatform.shared.audit.AuditLogService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.text.PlainText;

/**
 * Configuracion del gimnasio desde el panel (Diseno 08, seccion 3).
 * Solo gym.settings.manage GLOBAL (administrador general). Auditado con
 * los valores antes y despues. Los cambios de reglas aplican hacia
 * adelante: no alteran reservas ya hechas.
 */
@Service
public class GymSettingsAdminService {

	private final GymSettingsRepository repository;
	private final AccessControl accessControl;
	private final AuditLogService auditLogService;
	private final String defaultName;
	private final String defaultTimezone;

	public GymSettingsAdminService(GymSettingsRepository repository, AccessControl accessControl,
			AuditLogService auditLogService, @Value("${gym.default-name:Gimnasio}") String defaultName,
			@Value("${gym.default-timezone}") String defaultTimezone) {
		this.repository = repository;
		this.accessControl = accessControl;
		this.auditLogService = auditLogService;
		this.defaultName = defaultName;
		this.defaultTimezone = defaultTimezone;
	}

	@Transactional(readOnly = true)
	public GymSettingsView get(UUID actorId) {
		accessControl.requireGlobal(actorId, Permissions.GYM_SETTINGS_MANAGE);
		return repository.findSingleton().map(s -> view(s, true))
				.orElseGet(() -> view(new GymSettings(defaultName, defaultTimezone), false));
	}

	/** Reemplaza toda la configuracion editable. Si aun no existe la fila, la crea. */
	@Transactional
	public GymSettingsView update(UUID actorId, SettingsUpdate data) {
		accessControl.requireGlobal(actorId, Permissions.GYM_SETTINGS_MANAGE);
		String name = requireText(data.name(), 120, "nombre del gimnasio");
		String timezone = requireTimezone(data.timezone());
		requireReminderOrder(data.rules());
		GymSettings settings = repository.findSingleton().orElse(null);
		Map<String, Object> before = settings == null ? null : settings.describe();
		if (settings == null) {
			settings = new GymSettings(name, timezone);
		}
		settings.update(name, optionalText(data.legalName(), 200, "razón social"),
				optionalText(data.taxId(), 30, "NIT"), timezone, optionalText(data.contactEmail(), 254, "correo"),
				optionalText(data.contactPhone(), 30, "teléfono"), data.graceDays(), data.rules());
		repository.saveAndFlush(settings);
		auditLogService.record(actorId, "GYM_SETTINGS_UPDATED", "gym_settings", null, null, before,
				settings.describe());
		return view(settings, true);
	}

	/** El segundo aviso de vencimiento va despues del primero (o esta apagado con 0). */
	private static void requireReminderOrder(GymRules rules) {
		if (rules.membershipReminderSecondDays() >= rules.membershipReminderFirstDays()) {
			throw new BusinessRuleException("REMINDER_ORDER_INVALID", "Avisos de vencimiento no válidos",
					"El segundo aviso debe enviarse menos días antes que el primero (o usa 0 para no enviarlo).");
		}
	}

	private static String requireTimezone(String value) {
		try {
			return ZoneId.of(value == null ? "" : value.strip()).getId();
		}
		catch (DateTimeException ex) {
			throw new BusinessRuleException("TIMEZONE_INVALID", "Zona horaria no válida",
					"Usa una zona horaria IANA, por ejemplo America/Bogota.");
		}
	}

	private static String requireText(String value, int max, String field) {
		String clean = optionalText(value, max, field);
		if (clean == null) {
			throw new BusinessRuleException("TEXT_REQUIRED", "Dato obligatorio", "Escribe el " + field + ".");
		}
		return clean;
	}

	private static String optionalText(String value, int max, String field) {
		String clean = PlainText.clean(value);
		if (clean != null && clean.length() > max) {
			throw new BusinessRuleException("TEXT_TOO_LONG", "Texto demasiado largo",
					"El campo " + field + " admite hasta " + max + " caracteres.");
		}
		return clean;
	}

	private static GymSettingsView view(GymSettings s, boolean configured) {
		return new GymSettingsView(configured, s.getName(), s.getLegalName(), s.getTaxId(), s.getTimezone(),
				s.getCountryCode(), s.getCurrency(), s.getContactEmail(), s.getContactPhone(), s.getGraceDays(),
				s.rules());
	}

	public record SettingsUpdate(String name, String legalName, String taxId, String timezone, String contactEmail,
			String contactPhone, int graceDays, GymRules rules) {
	}

	/** configured = false: aun no se ha guardado; se muestran los valores por defecto. */
	public record GymSettingsView(boolean configured, String name, String legalName, String taxId, String timezone,
			String countryCode, String currency, String contactEmail, String contactPhone, int graceDays,
			GymRules rules) {
	}

}
