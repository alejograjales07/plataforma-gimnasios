package co.gymplatform.classes.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.AccessControl;
import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.gymmanagement.domain.Permissions;
import co.gymplatform.notifications.application.Notifier;
import co.gymplatform.shared.audit.AuditLogService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.error.ResourceNotFoundException;
import co.gymplatform.shared.text.PlainText;

/**
 * Cambios del gimnasio sobre sesiones concretas (Diseno 07, seccion 2):
 * - Cancelar una sesion (festivo, imprevisto) con motivo: sus reservas
 *   pasan a CANCELLED_BY_GYM y se liberan los cupos.
 * - Cambiar el instructor de una sesion (reemplazo por un dia).
 * Solo classes.manage en la sede y antes de que la sesion empiece. Auditado.
 * Cada persona con reserva recibe un aviso con el motivo (Etapa 10) y
 * ademas lo ve en "Mis reservas" y en la seccion Clases.
 */
@Service
public class ClassSessionAdminService {

	static final int MAX_REASON = 500;

	private final JdbcTemplate jdbc;
	private final AccessControl accessControl;
	private final InstructorQueryService instructorQueryService;
	private final AuditLogService auditLogService;
	private final Notifier notifier;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final Clock clock;

	public ClassSessionAdminService(JdbcTemplate jdbc, AccessControl accessControl,
			InstructorQueryService instructorQueryService, AuditLogService auditLogService, Notifier notifier,
			GymSettingsQueryService gymSettingsQueryService, Clock clock) {
		this.jdbc = jdbc;
		this.accessControl = accessControl;
		this.instructorQueryService = instructorQueryService;
		this.auditLogService = auditLogService;
		this.notifier = notifier;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.clock = clock;
	}

	@Transactional
	public SessionChange cancel(UUID actorId, UUID sessionId, String reason) {
		SessionRow session = lockOpenSession(actorId, sessionId);
		String cleanReason = requireReason(reason);
		int reservations = cancelRows(session.id(), actorId, cleanReason, clock.instant());
		Map<String, Object> after = new LinkedHashMap<>();
		after.put("reason", cleanReason);
		after.put("cancelledReservations", reservations);
		auditLogService.record(actorId, "CLASS_SESSION_CANCELLED", "class_session", sessionId, session.branchId(),
				null, after);
		return view(sessionId, reservations);
	}

	/** instructorUserId nulo = la sesion queda sin instructor asignado. */
	@Transactional
	public SessionChange changeInstructor(UUID actorId, UUID sessionId, UUID instructorUserId) {
		SessionRow session = lockOpenSession(actorId, sessionId);
		if (instructorUserId != null && !instructorQueryService.isApprovedAt(instructorUserId, session.branchId())) {
			throw new BusinessRuleException("INSTRUCTOR_NOT_APPROVED", "Instructor no autorizado",
					"Esa persona no es un instructor aprobado en esta sede.");
		}
		if (instructorUserId == null ? session.instructorId() != null : !instructorUserId.equals(session.instructorId())) {
			jdbc.update("UPDATE class_sessions SET instructor_user_id = ?, updated_at = ? WHERE id = ?", instructorUserId,
					Timestamp.from(clock.instant()), sessionId);
			Map<UUID, String> names = instructorQueryService.namesOf(
					Stream.of(session.instructorId(), instructorUserId).filter(id -> id != null).toList());
			Map<String, Object> before = new LinkedHashMap<>();
			before.put("instructor", session.instructorId() == null ? null : names.get(session.instructorId()));
			Map<String, Object> after = new LinkedHashMap<>();
			after.put("instructor", instructorUserId == null ? null : names.get(instructorUserId));
			auditLogService.record(actorId, "CLASS_SESSION_INSTRUCTOR_CHANGED", "class_session", sessionId,
					session.branchId(), before, after);
		}
		return view(sessionId, 0);
	}

	/**
	 * Para cancelar un horario completo: cancela sus sesiones que aun no
	 * empiezan y devuelve cuantas sesiones y reservas cancelo. Debe llamarse dentro
	 * de la transaccion de quien cancela el horario (que ya valido permisos).
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public Cancelled cancelFutureSessionsOf(UUID scheduleId, UUID actorId, String reason, Instant now) {
		List<UUID> sessions = jdbc.queryForList("""
				SELECT id FROM class_sessions WHERE schedule_id = ? AND status = 'SCHEDULED' AND starts_at > ?
				ORDER BY starts_at FOR UPDATE""", UUID.class, scheduleId, Timestamp.from(now));
		int reservations = 0;
		for (UUID id : sessions) {
			reservations += cancelRows(id, actorId, reason, now);
		}
		return new Cancelled(sessions.size(), reservations);
	}

	/**
	 * Para desactivar una sede: cancela TODAS sus sesiones que aun no empiezan
	 * (y sus reservas). Dentro de la transaccion de quien desactiva.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public Cancelled cancelFutureSessionsInBranch(UUID branchId, UUID actorId, String reason, Instant now) {
		List<UUID> sessions = jdbc.queryForList("""
				SELECT id FROM class_sessions WHERE branch_id = ? AND status = 'SCHEDULED' AND starts_at > ?
				ORDER BY starts_at FOR UPDATE""", UUID.class, branchId, Timestamp.from(now));
		int reservations = 0;
		for (UUID id : sessions) {
			reservations += cancelRows(id, actorId, reason, now);
		}
		return new Cancelled(sessions.size(), reservations);
	}

	/** Motivo obligatorio, en texto plano, hasta 500 caracteres. */
	static String requireReason(String reason) {
		String clean = PlainText.clean(reason);
		if (clean == null) {
			throw new BusinessRuleException("REASON_REQUIRED", "Falta el motivo", "Indica el motivo de la cancelación.");
		}
		if (clean.length() > MAX_REASON) {
			throw new BusinessRuleException("TEXT_TOO_LONG", "Motivo demasiado largo",
					"El motivo admite hasta " + MAX_REASON + " caracteres.");
		}
		return clean;
	}

	/**
	 * Cancela la sesion y sus reservas vigentes, y avisa a cada persona que
	 * tenia reserva. Si alguien ya habia marcado asistencia (30 minutos
	 * antes), se borra: la clase no se realizo.
	 */
	private int cancelRows(UUID sessionId, UUID actorId, String reason, Instant now) {
		List<Map<String, Object>> cancelled = jdbc.queryForList("""
				UPDATE class_reservations
				SET status = 'CANCELLED_BY_GYM', cancelled_at = ?, cancellation_reason = ?,
				    attendance = NULL, attendance_marked_by = NULL, attendance_marked_at = NULL
				WHERE session_id = ? AND status = 'BOOKED'
				RETURNING id, user_id""", Timestamp.from(now), reason, sessionId);
		jdbc.update("""
				UPDATE class_sessions
				SET status = 'CANCELLED', cancelled_at = ?, cancelled_by = ?, cancellation_reason = ?,
				    reserved_count = 0, updated_at = ?
				WHERE id = ?""", Timestamp.from(now), actorId, reason, Timestamp.from(now), sessionId);
		if (!cancelled.isEmpty()) {
			ClassNotices.SessionInfo info = sessionInfo(sessionId);
			ZoneId zone = gymSettingsQueryService.gymZone();
			for (Map<String, Object> row : cancelled) {
				notifier.notify(ClassNotices.sessionCancelled((UUID) row.get("user_id"), (UUID) row.get("id"), info,
						reason, zone));
			}
		}
		return cancelled.size();
	}

	/** Nombre de la clase, sede y hora de una sesion, para los avisos. */
	ClassNotices.SessionInfo sessionInfo(UUID sessionId) {
		return jdbc.queryForObject("""
				SELECT s.id, t.name AS class_name, b.name AS branch_name, s.starts_at
				FROM class_sessions s JOIN class_types t ON t.id = s.class_type_id JOIN branches b ON b.id = s.branch_id
				WHERE s.id = ?""", (rs, i) -> new ClassNotices.SessionInfo(rs.getObject("id", UUID.class),
				rs.getString("class_name"), rs.getString("branch_name"), rs.getTimestamp("starts_at").toInstant()),
				sessionId);
	}

	/** Bloquea la sesion, exige el permiso en su sede y que siga programada y sin empezar. */
	private SessionRow lockOpenSession(UUID actorId, UUID sessionId) {
		List<SessionRow> found = jdbc.query("""
				SELECT id, branch_id, instructor_user_id, starts_at, status FROM class_sessions WHERE id = ? FOR UPDATE""",
				(rs, i) -> new SessionRow(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
						rs.getObject("instructor_user_id", UUID.class), rs.getTimestamp("starts_at").toInstant(),
						rs.getString("status")),
				sessionId);
		if (found.isEmpty()) {
			throw new ResourceNotFoundException("SESSION_NOT_FOUND", "Clase no encontrada",
					"No existe una clase con ese identificador.");
		}
		SessionRow session = found.get(0);
		accessControl.requireInBranch(actorId, Permissions.CLASSES_MANAGE, session.branchId());
		if ("CANCELLED".equals(session.status())) {
			throw new ConflictException("SESSION_CANCELLED", "Clase cancelada", "Esta clase ya fue cancelada.");
		}
		if (!session.startsAt().isAfter(clock.instant())) {
			throw new BusinessRuleException("SESSION_STARTED", "La clase ya empezó",
					"No se modifica una clase que ya empezó.");
		}
		return session;
	}

	private SessionChange view(UUID sessionId, int cancelledReservations) {
		Map<String, Object> row = jdbc.queryForMap(
				"SELECT status, cancellation_reason, instructor_user_id, reserved_count FROM class_sessions WHERE id = ?",
				sessionId);
		UUID instructor = (UUID) row.get("instructor_user_id");
		String name = instructor == null ? null : instructorQueryService.namesOf(List.of(instructor)).get(instructor);
		return new SessionChange(sessionId, (String) row.get("status"), (String) row.get("cancellation_reason"), name,
				((Number) row.get("reserved_count")).intValue(), cancelledReservations);
	}

	private record SessionRow(UUID id, UUID branchId, UUID instructorId, Instant startsAt, String status) {
	}

	public record Cancelled(int sessions, int reservations) {
	}

	/** Resultado de un cambio sobre una sesion. */
	public record SessionChange(UUID sessionId, String status, String cancellationReason, String instructorName,
			int reservedCount, int cancelledReservations) {
	}

}
