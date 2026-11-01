package co.gymplatform.moderation.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.AccessControl;
import co.gymplatform.gymmanagement.domain.Permissions;
import co.gymplatform.identity.application.AccountQueryService;
import co.gymplatform.identity.application.ProfileService;
import co.gymplatform.shared.audit.AuditLogService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.error.ResourceNotFoundException;
import co.gymplatform.shared.text.PlainText;

/**
 * Panel de moderacion (Diseno 06, seccion 9). Todo exige el permiso GLOBAL
 * "moderation.manage" (MODERATOR, GYM_ADMIN) y TODA accion queda auditada.
 *
 * - Ver reportes, incluido el contenido aunque ya este oculto.
 * - Ocultar o restaurar publicaciones y comentarios (resuelve o descarta
 *   los reportes abiertos sobre ese contenido).
 * - Descartar un reporte.
 * - Restringir a un usuario por dias (puede leer, no participar) y levantarlo.
 */
@Service
public class ModerationService {

	static final int MAX_RESTRICTION_DAYS = 90;

	private final JdbcTemplate jdbc;
	private final AccessControl accessControl;
	private final ProfileService profileService;
	private final AccountQueryService accountQueryService;
	private final AuditLogService auditLogService;
	private final Clock clock;

	public ModerationService(JdbcTemplate jdbc, AccessControl accessControl, ProfileService profileService,
			AccountQueryService accountQueryService, AuditLogService auditLogService, Clock clock) {
		this.jdbc = jdbc;
		this.accessControl = accessControl;
		this.profileService = profileService;
		this.accountQueryService = accountQueryService;
		this.auditLogService = auditLogService;
		this.clock = clock;
	}

	// ---------------------------------------------------------------- reportes

	@Transactional(readOnly = true)
	public List<ReportView> reports(UUID actorId, String status) {
		accessControl.requireGlobal(actorId, Permissions.MODERATION_MANAGE);
		String wanted = status == null || status.isBlank() ? "OPEN" : status.strip().toUpperCase();
		if (!List.of("OPEN", "RESOLVED", "DISMISSED").contains(wanted)) {
			throw new BusinessRuleException("INVALID_STATUS", "Estado no válido", "Usa OPEN, RESOLVED o DISMISSED.");
		}
		List<Map<String, Object>> rows = jdbc.queryForList("""
				SELECT r.id, r.reporter_id, r.post_id, r.comment_id, r.reported_user_id, r.reason, r.details, r.status,
				       r.created_at,
				       coalesce(p.body, c.body) AS content_body,
				       coalesce(p.status, c.status) AS content_status,
				       coalesce(p.author_id, c.author_id) AS content_author
				FROM content_reports r
				LEFT JOIN posts p ON p.id = r.post_id
				LEFT JOIN comments c ON c.id = r.comment_id
				WHERE r.status = ?
				ORDER BY r.created_at
				LIMIT 200""", wanted);
		List<UUID> people = new ArrayList<>();
		rows.forEach(r -> {
			people.add((UUID) r.get("reporter_id"));
			if (r.get("content_author") != null) {
				people.add((UUID) r.get("content_author"));
			}
			if (r.get("reported_user_id") != null) {
				people.add((UUID) r.get("reported_user_id"));
			}
		});
		Map<UUID, String> aliases = accountQueryService.aliasesOf(people.stream().distinct().toList());
		return rows.stream().map(r -> {
			String type = r.get("post_id") != null ? "POST" : r.get("comment_id") != null ? "COMMENT" : "USER";
			UUID target = (UUID) (r.get("post_id") != null ? r.get("post_id")
					: r.get("comment_id") != null ? r.get("comment_id") : r.get("reported_user_id"));
			UUID author = (UUID) (r.get("content_author") != null ? r.get("content_author") : r.get("reported_user_id"));
			return new ReportView((UUID) r.get("id"), type, target, aliases.get(author), (String) r.get("content_body"),
					(String) r.get("content_status"), aliases.get((UUID) r.get("reporter_id")), (String) r.get("reason"),
					(String) r.get("details"), (String) r.get("status"), ((Timestamp) r.get("created_at")).toInstant());
		}).toList();
	}

	@Transactional
	public void dismissReport(UUID actorId, UUID reportId, String note) {
		accessControl.requireGlobal(actorId, Permissions.MODERATION_MANAGE);
		Instant now = clock.instant();
		int updated = jdbc.update("""
				UPDATE content_reports SET status = 'DISMISSED', resolved_by = ?, resolved_at = ?, resolution_note = ?
				WHERE id = ? AND status = 'OPEN'""", actorId, Timestamp.from(now), PlainText.clean(note), reportId);
		if (updated == 0) {
			throw new ResourceNotFoundException("REPORT_NOT_FOUND", "Reporte no encontrado", "No hay un reporte abierto con ese identificador.");
		}
		auditLogService.record(actorId, "REPORT_DISMISSED", "content_report", reportId);
	}

	// ------------------------------------------------- ocultar y restaurar

	@Transactional
	public void hide(UUID actorId, ContentType type, UUID contentId, String reason) {
		accessControl.requireGlobal(actorId, Permissions.MODERATION_MANAGE);
		String cleanReason = requireReason(reason);
		requireExists(type, contentId);
		Instant now = clock.instant();
		int updated = jdbc.update("""
				UPDATE %s SET status = 'HIDDEN_BY_MODERATION', hidden_at = ?, hidden_by = ?, hidden_reason = ?,
				              updated_at = ?
				WHERE id = ? AND status = 'VISIBLE'""".formatted(type.table), Timestamp.from(now), actorId, cleanReason,
				Timestamp.from(now), contentId);
		if (updated == 0) {
			throw new ConflictException("CONTENT_NOT_VISIBLE", "No está visible",
					"Ese contenido ya está oculto o fue borrado por su autor.");
		}
		closeReports(type.reportColumn, contentId, "RESOLVED", actorId, cleanReason, now);
		auditLogService.record(actorId, "CONTENT_HIDDEN", type.entity, contentId, null, null, Map.of("reason", cleanReason));
	}

	@Transactional
	public void restore(UUID actorId, ContentType type, UUID contentId, String note) {
		accessControl.requireGlobal(actorId, Permissions.MODERATION_MANAGE);
		requireExists(type, contentId);
		Instant now = clock.instant();
		int updated = jdbc.update("""
				UPDATE %s SET status = 'VISIBLE', hidden_at = NULL, hidden_by = NULL, hidden_reason = NULL, updated_at = ?
				WHERE id = ? AND status = 'HIDDEN_BY_MODERATION'""".formatted(type.table), Timestamp.from(now), contentId);
		if (updated == 0) {
			throw new ConflictException("CONTENT_NOT_HIDDEN", "No está oculto", "Ese contenido no está oculto por moderación.");
		}
		String cleanNote = PlainText.clean(note);
		closeReports(type.reportColumn, contentId, "DISMISSED", actorId, cleanNote, now);
		auditLogService.record(actorId, "CONTENT_RESTORED", type.entity, contentId, null, null,
				cleanNote == null ? null : Map.of("note", cleanNote));
	}

	// ------------------------------------------------------------ restricciones

	@Transactional
	public RestrictionView restrict(UUID actorId, String alias, int days, String reason) {
		accessControl.requireGlobal(actorId, Permissions.MODERATION_MANAGE);
		UUID userId = resolveUser(alias);
		if (userId.equals(actorId)) {
			throw new BusinessRuleException("SELF_RESTRICTION", "No aplica", "No puedes restringir tu propia cuenta.");
		}
		if (days < 1 || days > MAX_RESTRICTION_DAYS) {
			throw new BusinessRuleException("INVALID_DAYS", "Duración no válida",
					"La restricción debe durar entre 1 y " + MAX_RESTRICTION_DAYS + " días.");
		}
		String cleanReason = requireReason(reason);
		Instant now = clock.instant();
		Instant until = now.plus(Duration.ofDays(days));
		UUID id = jdbc.queryForObject("""
				INSERT INTO user_restrictions (user_id, restricted_until, reason, created_by, created_at)
				VALUES (?, ?, ?, ?, ?) RETURNING id""", UUID.class, userId, Timestamp.from(until), cleanReason, actorId,
				Timestamp.from(now));
		closeReports("reported_user_id", userId, "RESOLVED", actorId, cleanReason, now);
		auditLogService.record(actorId, "USER_RESTRICTED", "user", userId, null, null,
				Map.of("days", days, "until", until.toString(), "reason", cleanReason));
		return new RestrictionView(id, accountQueryService.aliasesOf(List.of(userId)).get(userId), until, cleanReason);
	}

	@Transactional
	public void liftRestriction(UUID actorId, String alias) {
		accessControl.requireGlobal(actorId, Permissions.MODERATION_MANAGE);
		UUID userId = resolveUser(alias);
		Instant now = clock.instant();
		int lifted = jdbc.update("""
				UPDATE user_restrictions SET lifted_at = ?, lifted_by = ?
				WHERE user_id = ? AND lifted_at IS NULL AND restricted_until > ?""", Timestamp.from(now), actorId, userId,
				Timestamp.from(now));
		if (lifted == 0) {
			throw new ResourceNotFoundException("NO_ACTIVE_RESTRICTION", "Sin restricción", "Esa persona no tiene una restricción vigente.");
		}
		auditLogService.record(actorId, "USER_RESTRICTION_LIFTED", "user", userId);
	}

	@Transactional(readOnly = true)
	public List<RestrictionView> activeRestrictions(UUID actorId) {
		accessControl.requireGlobal(actorId, Permissions.MODERATION_MANAGE);
		List<Map<String, Object>> rows = jdbc.queryForList("""
				SELECT id, user_id, restricted_until, reason FROM user_restrictions
				WHERE lifted_at IS NULL AND restricted_until > ? ORDER BY restricted_until""", Timestamp.from(clock.instant()));
		Map<UUID, String> aliases = accountQueryService.aliasesOf(rows.stream().map(r -> (UUID) r.get("user_id")).distinct().toList());
		return rows.stream().map(r -> new RestrictionView((UUID) r.get("id"), aliases.get((UUID) r.get("user_id")),
				((Timestamp) r.get("restricted_until")).toInstant(), (String) r.get("reason"))).toList();
	}

	// ---------------------------------------------------------------- ayudas

	private void closeReports(String column, UUID targetId, String status, UUID actorId, String note, Instant now) {
		jdbc.update("""
				UPDATE content_reports SET status = ?, resolved_by = ?, resolved_at = ?, resolution_note = ?
				WHERE %s = ? AND status = 'OPEN'""".formatted(column), status, actorId, Timestamp.from(now), note, targetId);
	}

	private void requireExists(ContentType type, UUID contentId) {
		Boolean exists = jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM %s WHERE id = ?)".formatted(type.table),
				Boolean.class, contentId);
		if (!Boolean.TRUE.equals(exists)) {
			throw new ResourceNotFoundException("CONTENT_NOT_FOUND", "No encontrado", "No existe ese contenido.");
		}
	}

	private UUID resolveUser(String alias) {
		return profileService.findByAlias(alias).map(p -> p.userId()).orElseThrow(() -> new ResourceNotFoundException(
				"MEMBER_NOT_FOUND", "Miembro no encontrado", "No encontramos a ningún miembro con ese alias."));
	}

	private static String requireReason(String reason) {
		String clean = PlainText.clean(reason);
		if (clean == null) {
			throw new BusinessRuleException("REASON_REQUIRED", "Falta el motivo", "Indica el motivo.");
		}
		if (clean.length() > 500) {
			throw new BusinessRuleException("TEXT_TOO_LONG", "Motivo demasiado largo", "El motivo admite hasta 500 caracteres.");
		}
		return clean;
	}

	/** Contenido moderable: tabla, columna en los reportes y nombre para la auditoria. */
	public enum ContentType {
		POST("posts", "post_id", "post"),
		COMMENT("comments", "comment_id", "comment");

		private final String table;
		private final String reportColumn;
		private final String entity;

		ContentType(String table, String reportColumn, String entity) {
			this.table = table;
			this.reportColumn = reportColumn;
			this.entity = entity;
		}
	}

	/** author = autor del contenido o usuario reportado. */
	public record ReportView(UUID id, String targetType, UUID targetId, String authorAlias, String contentBody,
			String contentStatus, String reporterAlias, String reason, String details, String status,
			Instant createdAt) {
	}

	public record RestrictionView(UUID id, String alias, Instant until, String reason) {
	}

}
