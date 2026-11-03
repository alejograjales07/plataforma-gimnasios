package co.gymplatform.classes.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonFormat;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.AuthorizationQueryService;
import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.gymmanagement.domain.Permissions;
import co.gymplatform.identity.application.MemberIdentityService;
import co.gymplatform.identity.application.MemberIdentityService.RosterName;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.error.ForbiddenException;
import co.gymplatform.shared.error.ResourceNotFoundException;

/**
 * Lista de inscritos y asistencia de una sesion (Diseno 07, seccion 2.2).
 *
 * La ven y la marcan:
 * - el instructor DE ESA SESION (con classes.attendees.read en la sede), y
 * - la recepcion y la administracion de la sede (checkins.register en la sede).
 * Un instructor no ve las clases de otros instructores.
 *
 * Solo alias y nombre: nunca documento, telefono ni correo (Diseno 02, regla 7).
 * La asistencia se marca desde 30 minutos antes del inicio y hasta 7 dias
 * despues del final (para corregir errores); queda registrado quien la marco.
 */
@Service
public class ClassRosterService {

	static final Duration MARK_FROM_BEFORE_START = Duration.ofMinutes(30);
	static final Duration MARK_UNTIL_AFTER_END = Duration.ofDays(7);

	private final JdbcTemplate jdbc;
	private final AuthorizationQueryService authorizationQueryService;
	private final MemberIdentityService memberIdentityService;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final Clock clock;

	public ClassRosterService(JdbcTemplate jdbc, AuthorizationQueryService authorizationQueryService,
			MemberIdentityService memberIdentityService, GymSettingsQueryService gymSettingsQueryService, Clock clock) {
		this.jdbc = jdbc;
		this.authorizationQueryService = authorizationQueryService;
		this.memberIdentityService = memberIdentityService;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public Roster roster(UUID actorId, UUID sessionId) {
		SessionRow session = loadSession(sessionId);
		requireRosterAccess(actorId, session);
		List<Map<String, Object>> rows = jdbc.queryForList("""
				SELECT id, user_id, attendance, created_at FROM class_reservations
				WHERE session_id = ? AND status = 'BOOKED' ORDER BY created_at, id""", sessionId);
		Map<UUID, RosterName> names = memberIdentityService
				.rosterNamesOf(rows.stream().map(r -> (UUID) r.get("user_id")).toList());
		List<Attendee> attendees = rows.stream().map(r -> {
			RosterName name = names.get((UUID) r.get("user_id"));
			return new Attendee((UUID) r.get("id"), name == null ? null : name.alias(),
					name == null ? null : name.fullName(), (String) r.get("attendance"),
					((Timestamp) r.get("created_at")).toInstant());
		}).toList();
		ZoneId zone = gymSettingsQueryService.gymZone();
		return new Roster(sessionId, session.typeName(), LocalDate.ofInstant(session.startsAt(), zone),
				LocalTime.ofInstant(session.startsAt(), zone), session.status(), session.capacity(), attendees.size(),
				attendees);
	}

	@Transactional
	public Attendee markAttendance(UUID actorId, UUID reservationId, String attendance) {
		if (!"ATTENDED".equals(attendance) && !"NO_SHOW".equals(attendance)) {
			throw new BusinessRuleException("ATTENDANCE_INVALID", "Valor no válido", "Usa ATTENDED o NO_SHOW.");
		}
		List<Map<String, Object>> found = jdbc.queryForList(
				"SELECT session_id, user_id, status, created_at FROM class_reservations WHERE id = ? FOR UPDATE",
				reservationId);
		if (found.isEmpty()) {
			throw reservationNotFound();
		}
		Map<String, Object> reservation = found.get(0);
		SessionRow session = loadSession((UUID) reservation.get("session_id"));
		requireRosterAccess(actorId, session);
		if (!"BOOKED".equals(reservation.get("status"))) {
			throw new ConflictException("RESERVATION_NOT_ACTIVE", "Reserva cancelada",
					"No se marca asistencia de una reserva cancelada.");
		}
		if ("CANCELLED".equals(session.status())) {
			throw new ConflictException("SESSION_CANCELLED", "Clase cancelada", "Esta clase fue cancelada.");
		}
		Instant now = clock.instant();
		if (now.isBefore(session.startsAt().minus(MARK_FROM_BEFORE_START))) {
			throw new BusinessRuleException("ATTENDANCE_TOO_EARLY", "Aún no",
					"La asistencia se marca desde 30 minutos antes de la clase.");
		}
		if (now.isAfter(session.endsAt().plus(MARK_UNTIL_AFTER_END))) {
			throw new BusinessRuleException("ATTENDANCE_CLOSED", "Asistencia cerrada",
					"La asistencia se puede marcar o corregir hasta 7 días después de la clase.");
		}
		jdbc.update("""
				UPDATE class_reservations SET attendance = ?, attendance_marked_by = ?, attendance_marked_at = ?
				WHERE id = ?""", attendance, actorId, Timestamp.from(now), reservationId);
		UUID memberId = (UUID) reservation.get("user_id");
		RosterName name = memberIdentityService.rosterNamesOf(List.of(memberId)).get(memberId);
		return new Attendee(reservationId, name == null ? null : name.alias(), name == null ? null : name.fullName(),
				attendance, ((Timestamp) reservation.get("created_at")).toInstant());
	}

	/** El instructor de esa sesion, o recepcion / administracion de la sede. Si no, 403. */
	private void requireRosterAccess(UUID actorId, SessionRow session) {
		boolean frontDesk = authorizationQueryService.hasPermission(actorId, Permissions.CHECKINS_REGISTER,
				session.branchId());
		boolean ownInstructor = actorId.equals(session.instructorId()) && authorizationQueryService
				.hasPermission(actorId, Permissions.CLASSES_ATTENDEES_READ, session.branchId());
		if (!frontDesk && !ownInstructor) {
			throw new ForbiddenException("FORBIDDEN", "Acceso denegado",
					"Solo el instructor de la clase o el personal de la sede ven esta lista.");
		}
	}

	private SessionRow loadSession(UUID sessionId) {
		List<SessionRow> found = jdbc.query("""
				SELECT s.branch_id, s.instructor_user_id, s.starts_at, s.ends_at, s.status, s.capacity, t.name
				FROM class_sessions s JOIN class_types t ON t.id = s.class_type_id WHERE s.id = ?""",
				(rs, i) -> new SessionRow(rs.getObject("branch_id", UUID.class),
						rs.getObject("instructor_user_id", UUID.class), rs.getTimestamp("starts_at").toInstant(),
						rs.getTimestamp("ends_at").toInstant(), rs.getString("status"), rs.getInt("capacity"),
						rs.getString("name")),
				sessionId);
		if (found.isEmpty()) {
			throw new ResourceNotFoundException("SESSION_NOT_FOUND", "Clase no encontrada",
					"No existe una clase con ese identificador.");
		}
		return found.get(0);
	}

	private static ResourceNotFoundException reservationNotFound() {
		return new ResourceNotFoundException("RESERVATION_NOT_FOUND", "Reserva no encontrada",
				"No existe una reserva con ese identificador.");
	}

	private record SessionRow(UUID branchId, UUID instructorId, Instant startsAt, Instant endsAt, String status,
			int capacity, String typeName) {
	}

	public record Roster(UUID sessionId, String classTypeName, LocalDate date,
			@JsonFormat(pattern = "HH:mm") LocalTime startTime, String status, int capacity, int booked,
			List<Attendee> attendees) {
	}

	/** attendance: null (sin marcar), ATTENDED o NO_SHOW. */
	public record Attendee(UUID reservationId, String alias, String fullName, String attendance, Instant reservedAt) {
	}

}
