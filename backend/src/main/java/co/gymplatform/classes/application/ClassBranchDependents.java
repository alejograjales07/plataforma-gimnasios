package co.gymplatform.classes.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.classes.application.ClassSessionAdminService.Cancelled;
import co.gymplatform.gymmanagement.application.BranchDependents;
import co.gymplatform.social.application.NewsService;
import co.gymplatform.social.domain.NewsSource;

/**
 * Lo que el modulo de clases tiene comprometido en una sede (Diseno 08,
 * seccion 4). Al desactivarla se cancelan, con el motivo indicado:
 * horarios (y su noticia), sesiones futuras con sus reservas, franjas de
 * instructores y clases personalizadas futuras. Se CONSERVAN las
 * autorizaciones de instructores (sirven si la sede se reactiva).
 */
@Component
public class ClassBranchDependents implements BranchDependents {

	private final JdbcTemplate jdbc;
	private final ClassSessionAdminService sessionAdminService;
	private final NewsService newsService;
	private final PersonalClassNotifier personalClassNotifier;
	private final Clock clock;

	public ClassBranchDependents(JdbcTemplate jdbc, ClassSessionAdminService sessionAdminService,
			NewsService newsService, PersonalClassNotifier personalClassNotifier, Clock clock) {
		this.jdbc = jdbc;
		this.sessionAdminService = sessionAdminService;
		this.newsService = newsService;
		this.personalClassNotifier = personalClassNotifier;
		this.clock = clock;
	}

	@Override
	@Transactional(readOnly = true)
	public Impact impact(UUID branchId) {
		Timestamp now = Timestamp.from(clock.instant());
		Map<String, Integer> toCancel = new LinkedHashMap<>();
		toCancel.put("classSchedules", count(
				"SELECT count(*) FROM class_schedules WHERE branch_id = ? AND status = 'ACTIVE'", branchId));
		toCancel.put("classSessions", count(
				"SELECT count(*) FROM class_sessions WHERE branch_id = ? AND status = 'SCHEDULED' AND starts_at > ?",
				branchId, now));
		toCancel.put("classReservations", count("""
				SELECT count(*) FROM class_reservations r JOIN class_sessions s ON s.id = r.session_id
				WHERE s.branch_id = ? AND s.status = 'SCHEDULED' AND s.starts_at > ? AND r.status = 'BOOKED'""",
				branchId, now));
		toCancel.put("instructorSlots", count(
				"SELECT count(*) FROM instructor_slots WHERE branch_id = ? AND status <> 'CANCELLED' AND starts_at > ?",
				branchId, now));
		toCancel.put("personalBookings", count("""
				SELECT count(*) FROM personal_bookings b JOIN instructor_slots s ON s.id = b.slot_id
				WHERE s.branch_id = ? AND s.starts_at > ? AND b.status IN ('REQUESTED', 'CONFIRMED')""", branchId, now));
		Map<String, Integer> kept = new LinkedHashMap<>();
		kept.put("approvedInstructors", count(
				"SELECT count(*) FROM instructor_authorizations WHERE branch_id = ? AND status = 'APPROVED'", branchId));
		return new Impact(toCancel, kept);
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public Map<String, Integer> cancelForDeactivation(UUID branchId, UUID actorId, String reason) {
		Instant now = clock.instant();
		Timestamp ts = Timestamp.from(now);

		// Clases grupales: sesiones futuras y sus reservas, luego los horarios y sus noticias.
		Cancelled sessions = sessionAdminService.cancelFutureSessionsInBranch(branchId, actorId, reason, now);
		List<UUID> schedules = jdbc.queryForList("""
				UPDATE class_schedules SET status = 'CANCELLED', cancelled_at = ?, cancelled_by = ?,
				                           cancellation_reason = ?, updated_at = ?
				WHERE branch_id = ? AND status = 'ACTIVE' RETURNING id""", UUID.class, ts, actorId, reason, ts, branchId);
		schedules.forEach(id -> newsService.withdrawSystemNews(NewsSource.CLASS_OPENED, id, reason));

		// Clases personalizadas futuras: primero las reservas, luego las franjas.
		List<UUID> bookings = jdbc.queryForList("""
				UPDATE personal_bookings
				SET status = 'CANCELLED_BY_GYM', cancelled_at = ?, cancelled_by = ?, cancellation_reason = ?, updated_at = ?
				WHERE status IN ('REQUESTED', 'CONFIRMED')
				  AND slot_id IN (SELECT id FROM instructor_slots WHERE branch_id = ? AND starts_at > ?)
				RETURNING id""", UUID.class, ts, actorId, reason, ts, branchId, ts);
		bookings.forEach(id -> personalClassNotifier.cancelledByGym(id, reason, true));
		int slots = jdbc.update("""
				UPDATE instructor_slots SET status = 'CANCELLED', cancelled_at = ?, cancellation_reason = ?, updated_at = ?
				WHERE branch_id = ? AND status <> 'CANCELLED' AND starts_at > ?""", ts, reason, ts, branchId, ts);

		Map<String, Integer> cancelled = new LinkedHashMap<>();
		cancelled.put("classSchedules", schedules.size());
		cancelled.put("classSessions", sessions.sessions());
		cancelled.put("classReservations", sessions.reservations());
		cancelled.put("instructorSlots", slots);
		cancelled.put("personalBookings", bookings.size());
		return cancelled;
	}

	private int count(String sql, Object... args) {
		Integer value = jdbc.queryForObject(sql, Integer.class, args);
		return value == null ? 0 : value;
	}

}
