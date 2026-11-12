package co.gymplatform.notifications.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.notifications.domain.NotificationCategory;
import co.gymplatform.shared.audit.AuditLogService;
import co.gymplatform.shared.error.BusinessRuleException;

/**
 * Correo encendido o apagado por grupo (Diseno 09, seccion 4).
 *
 * Mientras la persona no elija, vale el valor por defecto del grupo y no
 * existe fila. Cada cambio guarda la fecha (consentimiento por canal) y
 * queda en la auditoria con el valor anterior y el nuevo, para conservar el
 * historial completo. Aplica a los avisos nuevos, no a los ya creados.
 */
@Service
public class NotificationPreferenceService {

	private final JdbcTemplate jdbc;
	private final AuditLogService auditLogService;
	private final Clock clock;

	public NotificationPreferenceService(JdbcTemplate jdbc, AuditLogService auditLogService, Clock clock) {
		this.jdbc = jdbc;
		this.auditLogService = auditLogService;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public List<PreferenceView> get(UUID userId) {
		Map<NotificationCategory, Stored> stored = stored(userId);
		List<PreferenceView> views = new ArrayList<>();
		for (NotificationCategory category : NotificationCategory.values()) {
			Stored choice = stored.get(category);
			views.add(choice == null ? new PreferenceView(category, category.emailByDefault(), true, null)
					: new PreferenceView(category, choice.emailEnabled(), false, choice.updatedAt()));
		}
		return views;
	}

	/** Cambia solo los grupos indicados. Los que ya tenian ese valor no se tocan. */
	@Transactional
	public List<PreferenceView> update(UUID userId, List<PreferenceChange> changes) {
		Map<NotificationCategory, Boolean> requested = new EnumMap<>(NotificationCategory.class);
		for (PreferenceChange change : changes) {
			if (requested.put(change.category(), change.emailEnabled()) != null) {
				throw new BusinessRuleException("PREFERENCE_DUPLICATED", "Grupo repetido",
						"Cada grupo de avisos puede aparecer una sola vez.");
			}
		}
		Map<NotificationCategory, Stored> stored = stored(userId);
		Map<String, Object> before = new LinkedHashMap<>();
		Map<String, Object> after = new LinkedHashMap<>();
		Timestamp now = Timestamp.from(clock.instant());
		requested.forEach((category, enabled) -> {
			Stored choice = stored.get(category);
			boolean current = choice == null ? category.emailByDefault() : choice.emailEnabled();
			if (current == enabled) {
				return;
			}
			jdbc.update("""
					INSERT INTO notification_preferences (user_id, category, email_enabled, updated_at)
					VALUES (?, ?, ?, ?)
					ON CONFLICT (user_id, category) DO UPDATE
					SET email_enabled = EXCLUDED.email_enabled, updated_at = EXCLUDED.updated_at""", userId,
					category.name(), enabled, now);
			before.put(category.name(), current);
			after.put(category.name(), enabled);
		});
		if (!after.isEmpty()) {
			auditLogService.record(userId, "NOTIFICATION_PREFERENCES_UPDATED", "user", userId, null, before, after);
		}
		return get(userId);
	}

	private Map<NotificationCategory, Stored> stored(UUID userId) {
		Map<NotificationCategory, Stored> stored = new EnumMap<>(NotificationCategory.class);
		jdbc.query("SELECT category, email_enabled, updated_at FROM notification_preferences WHERE user_id = ?",
				rs -> {
					stored.put(NotificationCategory.valueOf(rs.getString("category")), new Stored(
							rs.getBoolean("email_enabled"), rs.getTimestamp("updated_at").toInstant()));
				}, userId);
		return stored;
	}

	private record Stored(boolean emailEnabled, Instant updatedAt) {
	}

	public record PreferenceChange(NotificationCategory category, boolean emailEnabled) {
	}

	/** usingDefault = true: la persona aun no ha elegido; updatedAt es la fecha de su ultima eleccion. */
	public record PreferenceView(NotificationCategory category, boolean emailEnabled, boolean usingDefault,
			Instant updatedAt) {
	}

}
