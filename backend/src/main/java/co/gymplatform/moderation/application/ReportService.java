package co.gymplatform.moderation.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.identity.application.ProfileService;
import co.gymplatform.identity.application.ProfileService.PublicProfile;
import co.gymplatform.memberships.application.MembershipStatusService;
import co.gymplatform.shared.audit.AuditLogService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.error.ResourceNotFoundException;
import co.gymplatform.shared.error.TooManyRequestsException;
import co.gymplatform.shared.text.PlainText;
import co.gymplatform.social.application.CommentService;
import co.gymplatform.social.application.CommunityGuard;
import co.gymplatform.social.application.PostService;
import co.gymplatform.social.application.SocialGraph;

/**
 * Reportes de los miembros (Diseno 06, seccion 9).
 *
 * - Solo se reporta lo que se puede ver (si no, 404) y nunca lo propio.
 * - Una persona no reporta dos veces lo mismo mientras siga abierto.
 * - 10 reportes por dia.
 * - Con 3 reportes abiertos de personas DISTINTAS, la publicacion o el
 *   comentario se oculta solo, hasta que un moderador decida. Asi se protege
 *   a los miembros aunque no haya nadie del gimnasio revisando.
 * - Quien reporta no sabe si el contenido se oculto (respuesta neutra).
 */
@Service
public class ReportService {

	static final int REPORTS_PER_DAY = 10;
	static final int AUTO_HIDE_THRESHOLD = 3;
	static final Set<String> REASONS = Set.of("SPAM", "HARASSMENT", "INAPPROPRIATE", "OTHER");

	private final JdbcTemplate jdbc;
	private final CommunityGuard communityGuard;
	private final PostService postService;
	private final CommentService commentService;
	private final ProfileService profileService;
	private final MembershipStatusService membershipStatusService;
	private final SocialGraph socialGraph;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final AuditLogService auditLogService;
	private final Clock clock;

	public ReportService(JdbcTemplate jdbc, CommunityGuard communityGuard, PostService postService,
			CommentService commentService, ProfileService profileService,
			MembershipStatusService membershipStatusService, SocialGraph socialGraph,
			GymSettingsQueryService gymSettingsQueryService, AuditLogService auditLogService, Clock clock) {
		this.jdbc = jdbc;
		this.communityGuard = communityGuard;
		this.postService = postService;
		this.commentService = commentService;
		this.profileService = profileService;
		this.membershipStatusService = membershipStatusService;
		this.socialGraph = socialGraph;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.auditLogService = auditLogService;
		this.clock = clock;
	}

	@Transactional
	public void report(UUID me, NewReport report) {
		communityGuard.requireMember(me);
		String reason = report.reason() == null ? "" : report.reason().strip().toUpperCase(Locale.ROOT);
		if (!REASONS.contains(reason)) {
			throw new BusinessRuleException("INVALID_REASON", "Motivo no válido",
					"El motivo debe ser SPAM, HARASSMENT, INAPPROPRIATE u OTHER.");
		}
		String details = PlainText.clean(report.details());
		if (details != null && details.length() > 500) {
			throw new BusinessRuleException("TEXT_TOO_LONG", "Detalle demasiado largo", "El detalle admite hasta 500 caracteres.");
		}

		String column;
		UUID targetId;
		UUID owner;
		switch (report.targetType() == null ? "" : report.targetType().toUpperCase(Locale.ROOT)) {
			case "POST" -> {
				column = "post_id";
				targetId = requireId(report.targetId());
				owner = postService.requireInteractable(me, targetId);
			}
			case "COMMENT" -> {
				column = "comment_id";
				targetId = requireId(report.targetId());
				owner = commentService.requireVisibleComment(me, targetId);
			}
			case "USER" -> {
				column = "reported_user_id";
				PublicProfile profile = profileService.findByAlias(report.alias()).orElseThrow(ReportService::notFound);
				targetId = profile.userId();
				if (!targetId.equals(me) && (!membershipStatusService.isVerified(targetId)
						|| socialGraph.isBlockedEitherWay(me, targetId))) {
					throw notFound();
				}
				owner = targetId;
			}
			default -> throw new BusinessRuleException("INVALID_TARGET", "Qué reportas",
					"Indica si reportas una publicación (POST), un comentario (COMMENT) o un usuario (USER).");
		}
		if (owner.equals(me)) {
			throw new BusinessRuleException("SELF_REPORT", "No aplica", "No puedes reportar tu propio contenido ni tu cuenta.");
		}

		ZoneId zone = gymSettingsQueryService.gymZone();
		Instant now = clock.instant();
		Instant startOfDay = LocalDate.ofInstant(now, zone).atStartOfDay(zone).toInstant();
		Integer today = jdbc.queryForObject("SELECT count(*) FROM content_reports WHERE reporter_id = ? AND created_at >= ?",
				Integer.class, me, Timestamp.from(startOfDay));
		if (today != null && today >= REPORTS_PER_DAY) {
			throw TooManyRequestsException.dailyLimit("Llegaste al límite de " + REPORTS_PER_DAY + " reportes por día.");
		}
		// Se consulta antes de insertar: un error de la base de datos dejaria la
		// transaccion inservible. El indice unico queda como respaldo ante dos
		// envios simultaneos.
		Boolean alreadyOpen = jdbc.queryForObject("""
				SELECT EXISTS (SELECT 1 FROM content_reports WHERE reporter_id = ? AND %s = ? AND status = 'OPEN')"""
				.formatted(column), Boolean.class, me, targetId);
		if (Boolean.TRUE.equals(alreadyOpen)) {
			throw alreadyReported();
		}
		try {
			jdbc.update("""
					INSERT INTO content_reports (reporter_id, %s, reason, details, created_at) VALUES (?, ?, ?, ?, ?)"""
					.formatted(column), me, targetId, reason, details, Timestamp.from(now));
		}
		catch (DuplicateKeyException ex) {
			throw alreadyReported();
		}
		if (!"reported_user_id".equals(column)) {
			autoHideIfNeeded(column, targetId, now);
		}
	}

	private void autoHideIfNeeded(String column, UUID targetId, Instant now) {
		Integer reporters = jdbc.queryForObject("""
				SELECT count(DISTINCT reporter_id) FROM content_reports WHERE %s = ? AND status = 'OPEN'"""
				.formatted(column), Integer.class, targetId);
		if (reporters == null || reporters < AUTO_HIDE_THRESHOLD) {
			return;
		}
		String table = "post_id".equals(column) ? "posts" : "comments";
		int hidden = jdbc.update("""
				UPDATE %s SET status = 'HIDDEN_BY_MODERATION', hidden_at = ?, hidden_reason = ?, updated_at = ?
				WHERE id = ? AND status = 'VISIBLE'""".formatted(table), Timestamp.from(now),
				"Ocultado automáticamente: " + AUTO_HIDE_THRESHOLD + " reportes", Timestamp.from(now), targetId);
		if (hidden == 1) {
			auditLogService.record(null, "CONTENT_AUTO_HIDDEN", "post_id".equals(column) ? "post" : "comment",
					targetId, null, null, Map.of("reporters", reporters));
		}
	}

	private static ConflictException alreadyReported() {
		return new ConflictException("ALREADY_REPORTED", "Ya lo reportaste",
				"Ya reportaste esto. El equipo del gimnasio lo revisará.");
	}

	private static UUID requireId(UUID id) {
		if (id == null) {
			throw new BusinessRuleException("TARGET_REQUIRED", "Falta el contenido", "Indica el identificador de lo que reportas.");
		}
		return id;
	}

	private static ResourceNotFoundException notFound() {
		return new ResourceNotFoundException("NOT_FOUND", "No encontrado", "El contenido o la persona no existe.");
	}

	/** targetType POST/COMMENT (con targetId) o USER (con alias). */
	public record NewReport(String targetType, UUID targetId, String alias, String reason, String details) {
	}

}
