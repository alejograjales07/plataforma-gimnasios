package co.gymplatform.classes.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.memberships.application.MembershipCancelledEvent;
import co.gymplatform.memberships.application.MembershipStatusService;
import co.gymplatform.notifications.application.Notifier;
import co.gymplatform.shared.audit.AuditLogService;

/**
 * Al anular una membresia (Diseno 08, seccion 4) se revisan las reservas
 * FUTURAS de esa persona. Las que ya no esten cubiertas por otra membresia
 * vigente se cancelan con el motivo "Membresia anulada" (grupales liberan su
 * cupo; personalizadas reabren la franja). Si otra membresia las cubre, no
 * se toca nada. Corre dentro de la transaccion de la anulacion.
 */
@Component
public class MembershipCancellationListener {

	static final String REASON = "Membresía anulada";

	private final JdbcTemplate jdbc;
	private final MembershipStatusService membershipStatusService;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final AuditLogService auditLogService;
	private final Notifier notifier;
	private final PersonalClassNotifier personalClassNotifier;
	private final Clock clock;

	public MembershipCancellationListener(JdbcTemplate jdbc, MembershipStatusService membershipStatusService,
			GymSettingsQueryService gymSettingsQueryService, AuditLogService auditLogService, Notifier notifier,
			PersonalClassNotifier personalClassNotifier, Clock clock) {
		this.jdbc = jdbc;
		this.notifier = notifier;
		this.personalClassNotifier = personalClassNotifier;
		this.membershipStatusService = membershipStatusService;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.auditLogService = auditLogService;
		this.clock = clock;
	}

	@EventListener
	@Transactional(propagation = Propagation.MANDATORY)
	public void onMembershipCancelled(MembershipCancelledEvent event) {
		Instant now = clock.instant();
		Timestamp ts = Timestamp.from(now);
		ZoneId zone = gymSettingsQueryService.gymZone();
		UUID userId = event.userId();

		// Clases grupales reservadas que aun no empiezan.
		int group = 0;
		List<Map<String, Object>> reservations = jdbc.queryForList("""
				SELECT r.id, r.session_id, s.branch_id, s.starts_at
				FROM class_reservations r JOIN class_sessions s ON s.id = r.session_id
				WHERE r.user_id = ? AND r.status = 'BOOKED' AND s.status = 'SCHEDULED' AND s.starts_at > ?
				FOR UPDATE OF r""", userId, ts);
		for (Map<String, Object> r : reservations) {
			LocalDate day = LocalDate.ofInstant(((Timestamp) r.get("starts_at")).toInstant(), zone);
			if (!membershipStatusService.canBookGroupClass(userId, (UUID) r.get("branch_id"), day)) {
				jdbc.update("""
						UPDATE class_reservations SET status = 'CANCELLED_BY_GYM', cancelled_at = ?, cancellation_reason = ?
						WHERE id = ?""", ts, REASON, r.get("id"));
				jdbc.update("""
						UPDATE class_sessions SET reserved_count = reserved_count - 1, updated_at = ?
						WHERE id = ? AND reserved_count > 0""", ts, r.get("session_id"));
				group++;
			}
		}

		// Clases personalizadas pendientes o confirmadas que aun no empiezan.
		int personal = 0;
		List<Map<String, Object>> bookings = jdbc.queryForList("""
				SELECT b.id, b.slot_id, s.branch_id, s.starts_at
				FROM personal_bookings b JOIN instructor_slots s ON s.id = b.slot_id
				WHERE b.member_id = ? AND b.status IN ('REQUESTED', 'CONFIRMED') AND s.starts_at > ?
				FOR UPDATE OF b, s""", userId, ts);
		for (Map<String, Object> b : bookings) {
			LocalDate day = LocalDate.ofInstant(((Timestamp) b.get("starts_at")).toInstant(), zone);
			if (!membershipStatusService.canBookPersonalClass(userId, (UUID) b.get("branch_id"), day)) {
				jdbc.update("""
						UPDATE personal_bookings
						SET status = 'CANCELLED_BY_GYM', cancelled_at = ?, cancelled_by = ?, cancellation_reason = ?,
						    updated_at = ?
						WHERE id = ?""", ts, event.actorId(), REASON, ts, b.get("id"));
				jdbc.update("UPDATE instructor_slots SET status = 'OPEN', updated_at = ? WHERE id = ? AND status = 'BOOKED'",
						ts, b.get("slot_id"));
				// El instructor solo sabe que el gimnasio la cancelo, no por que.
				personalClassNotifier.cancelledByGym((UUID) b.get("id"), null, true);
				personal++;
			}
		}

		if (group + personal > 0) {
			Map<String, Object> after = new LinkedHashMap<>();
			after.put("cancelledClassReservations", group);
			after.put("cancelledPersonalBookings", personal);
			auditLogService.record(event.actorId(), "CLASS_BOOKINGS_CANCELLED_BY_MEMBERSHIP", "membership",
					event.membershipId(), null, null, after);
			// Un solo aviso con el total (ademas del aviso de membresia anulada).
			notifier.notify(ClassNotices.bookingsCancelledByMembership(userId, group + personal));
		}
	}

}
