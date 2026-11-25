package co.gymplatform.classes.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.notifications.application.Notifier;

/**
 * Recordatorio antes de una clase (Diseno 09, seccion 6): grupales
 * reservadas y personalizadas confirmadas (al miembro y al instructor).
 * Se avisa cuando faltan las horas configuradas (2 por defecto; 0 = apagado).
 *
 * Quien reserva (o confirma) cuando ya falta menos que eso no recibe
 * recordatorio: acaba de hacerlo. Cada reserva recibe uno solo (clave unica).
 */
@Service
public class ClassReminderService {

	/** Tope por ejecucion; el resto sale en la siguiente. */
	static final int MAX_PER_RUN = 1000;

	private final JdbcTemplate jdbc;
	private final Notifier notifier;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final PersonalClassNotifier personalClassNotifier;
	private final Clock clock;

	public ClassReminderService(JdbcTemplate jdbc, Notifier notifier, GymSettingsQueryService gymSettingsQueryService,
			PersonalClassNotifier personalClassNotifier, Clock clock) {
		this.jdbc = jdbc;
		this.notifier = notifier;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.personalClassNotifier = personalClassNotifier;
		this.clock = clock;
	}

	@Transactional
	public int remind() {
		return remind(clock.instant());
	}

	/** @return cuantos recordatorios nuevos se crearon. */
	@Transactional
	public int remind(Instant now) {
		int hours = gymSettingsQueryService.rules().classReminderHours();
		if (hours == 0) {
			return 0;
		}
		ZoneId zone = gymSettingsQueryService.gymZone();
		Duration window = Duration.ofHours(hours);
		int created = 0;
		for (Candidate c : jdbc.query("""
				SELECT r.id AS reservation_id, r.user_id, s.id AS session_id, t.name AS class_name,
				       b.name AS branch_name, s.starts_at
				FROM class_reservations r
				JOIN class_sessions s ON s.id = r.session_id
				JOIN class_types t ON t.id = s.class_type_id
				JOIN branches b ON b.id = s.branch_id
				JOIN users u ON u.id = r.user_id
				WHERE r.status = 'BOOKED' AND s.status = 'SCHEDULED' AND u.status = 'ACTIVE'
				  AND s.starts_at > ? AND s.starts_at <= ?
				  AND r.created_at <= s.starts_at - make_interval(hours => ?)
				  AND NOT EXISTS (SELECT 1 FROM notifications x WHERE x.dedup_key = 'CLASS_REMINDER:' || r.id::text)
				ORDER BY s.starts_at, r.id
				LIMIT ?""", (rs, i) -> new Candidate(rs.getObject("reservation_id", UUID.class),
				rs.getObject("user_id", UUID.class),
				new ClassNotices.SessionInfo(rs.getObject("session_id", UUID.class), rs.getString("class_name"),
						rs.getString("branch_name"), rs.getTimestamp("starts_at").toInstant())),
				Timestamp.from(now), Timestamp.from(now.plus(window)), hours, MAX_PER_RUN)) {
			if (notifier.notify(ClassNotices.groupClassReminder(c.userId(), c.reservationId(), c.session(), zone))) {
				created++;
			}
		}
		for (UUID bookingId : jdbc.queryForList("""
				SELECT b.id
				FROM personal_bookings b
				JOIN instructor_slots s ON s.id = b.slot_id
				JOIN users u ON u.id = b.member_id
				WHERE b.status = 'CONFIRMED' AND u.status = 'ACTIVE'
				  AND s.starts_at > ? AND s.starts_at <= ?
				  AND b.confirmed_at <= s.starts_at - make_interval(hours => ?)
				  AND NOT EXISTS (SELECT 1 FROM notifications x
				                  WHERE x.dedup_key = 'PERSONAL_REMINDER:' || b.id::text || ':MEMBER')
				ORDER BY s.starts_at, b.id
				LIMIT ?""", UUID.class, Timestamp.from(now), Timestamp.from(now.plus(window)), hours, MAX_PER_RUN)) {
			created += personalClassNotifier.reminder(bookingId);
		}
		return created;
	}

	private record Candidate(UUID reservationId, UUID userId, ClassNotices.SessionInfo session) {
	}

}
