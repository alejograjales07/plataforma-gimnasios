package co.gymplatform.classes.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.BranchQueryService;
import co.gymplatform.gymmanagement.application.BranchQueryService.BranchSummary;
import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.identity.application.AccountQueryService;
import co.gymplatform.memberships.application.MemberActivityProvider;

/**
 * Actividad de un miembro en clases, para la ficha de recepcion (Diseno 08,
 * seccion 5): proximas clases (grupales y personalizadas, maximo 10) y su
 * asistencia de los ultimos 30 dias. Los permisos los exige quien llama.
 */
@Component
public class ClassMemberActivity implements MemberActivityProvider {

	static final int MAX_UPCOMING = 10;
	static final Duration ATTENDANCE_WINDOW = Duration.ofDays(30);

	private final JdbcTemplate jdbc;
	private final BranchQueryService branchQueryService;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final AccountQueryService accountQueryService;
	private final Clock clock;

	public ClassMemberActivity(JdbcTemplate jdbc, BranchQueryService branchQueryService,
			GymSettingsQueryService gymSettingsQueryService, AccountQueryService accountQueryService, Clock clock) {
		this.jdbc = jdbc;
		this.branchQueryService = branchQueryService;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.accountQueryService = accountQueryService;
		this.clock = clock;
	}

	@Override
	@Transactional(readOnly = true)
	public MemberActivity activityOf(UUID userId) {
		Instant now = clock.instant();
		Timestamp ts = Timestamp.from(now);
		ZoneId zone = gymSettingsQueryService.gymZone();

		List<Map<String, Object>> group = jdbc.queryForList("""
				SELECT t.name AS title, s.branch_id, s.starts_at, r.status
				FROM class_reservations r
				JOIN class_sessions s ON s.id = r.session_id
				JOIN class_types t ON t.id = s.class_type_id
				WHERE r.user_id = ? AND r.status = 'BOOKED' AND s.status = 'SCHEDULED' AND s.ends_at > ?
				ORDER BY s.starts_at LIMIT ?""", userId, ts, MAX_UPCOMING);
		List<Map<String, Object>> personal = jdbc.queryForList("""
				SELECT b.instructor_user_id, p.display_name, s.branch_id, s.starts_at, b.status
				FROM personal_bookings b
				JOIN instructor_slots s ON s.id = b.slot_id
				JOIN instructor_profiles p ON p.user_id = b.instructor_user_id
				WHERE b.member_id = ? AND b.status IN ('REQUESTED', 'CONFIRMED') AND s.ends_at > ?
				ORDER BY s.starts_at LIMIT ?""", userId, ts, MAX_UPCOMING);

		List<UUID> branchIds = new ArrayList<>();
		group.forEach(r -> branchIds.add((UUID) r.get("branch_id")));
		personal.forEach(r -> branchIds.add((UUID) r.get("branch_id")));
		Map<UUID, String> branches = branchQueryService.summariesOf(branchIds.stream().distinct().toList()).stream()
				.collect(Collectors.toMap(BranchSummary::id, BranchSummary::name));
		Map<UUID, String> aliases = accountQueryService
				.aliasesOf(personal.stream().map(r -> (UUID) r.get("instructor_user_id")).distinct().toList());

		List<Upcoming> upcoming = new ArrayList<>();
		group.forEach(r -> upcoming.add(new Upcoming(((Timestamp) r.get("starts_at")).toInstant(), "GROUP",
				(String) r.get("title"), branches.get((UUID) r.get("branch_id")), (String) r.get("status"))));
		personal.forEach(r -> {
			String instructor = r.get("display_name") != null ? (String) r.get("display_name")
					: aliases.get((UUID) r.get("instructor_user_id"));
			upcoming.add(new Upcoming(((Timestamp) r.get("starts_at")).toInstant(), "PERSONAL",
					"Clase personalizada con " + instructor, branches.get((UUID) r.get("branch_id")),
					(String) r.get("status")));
		});
		List<UpcomingClass> next = upcoming.stream().sorted(Comparator.comparing(Upcoming::startsAt)).limit(MAX_UPCOMING)
				.map(u -> new UpcomingClass(u.kind(), u.title(), u.branchName(), LocalDate.ofInstant(u.startsAt(), zone),
						LocalTime.ofInstant(u.startsAt(), zone), u.status()))
				.toList();

		Timestamp since = Timestamp.from(now.minus(ATTENDANCE_WINDOW));
		Map<String, Object> groupStats = jdbc.queryForMap("""
				SELECT count(*) FILTER (WHERE r.attendance = 'ATTENDED') AS attended,
				       count(*) FILTER (WHERE r.attendance = 'NO_SHOW') AS no_show
				FROM class_reservations r JOIN class_sessions s ON s.id = r.session_id
				WHERE r.user_id = ? AND r.status = 'BOOKED' AND s.starts_at BETWEEN ? AND ?""", userId, since, ts);
		Map<String, Object> personalStats = jdbc.queryForMap("""
				SELECT count(*) FILTER (WHERE status = 'COMPLETED') AS completed,
				       count(*) FILTER (WHERE status = 'NO_SHOW') AS no_show
				FROM personal_bookings WHERE member_id = ? AND outcome_at BETWEEN ? AND ?""", userId, since, ts);
		return new MemberActivity(next, new AttendanceSummary(number(groupStats.get("attended")),
				number(groupStats.get("no_show")), number(personalStats.get("completed")),
				number(personalStats.get("no_show"))));
	}

	private static int number(Object value) {
		return value == null ? 0 : ((Number) value).intValue();
	}

	private record Upcoming(Instant startsAt, String kind, String title, String branchName, String status) {
	}

}
