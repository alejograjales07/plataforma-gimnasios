package co.gymplatform.classes.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.classes.domain.SessionCalendar;
import co.gymplatform.gymmanagement.application.BranchQueryService;
import co.gymplatform.gymmanagement.application.BranchQueryService.BranchSummary;
import co.gymplatform.gymmanagement.application.GymSettingsQueryService;

/**
 * Crea las sesiones concretas de los horarios activos para las proximas
 * semanas (gym.classes.sessions-ahead-weeks). Se puede ejecutar las veces
 * que sea: la base de datos impide duplicar una sesion (schedule_id, starts_at)
 * y aqui simplemente se omite la que ya existe.
 */
@Service
public class ClassSessionGenerator {

	private static final String SELECT_SCHEDULE = """
			SELECT id, class_type_id, branch_id, instructor_user_id, day_of_week, start_time, duration_minutes,
			       capacity, valid_from, valid_until
			FROM class_schedules
			""";

	private final JdbcTemplate jdbc;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final BranchQueryService branchQueryService;
	private final ClassesProperties properties;
	private final Clock clock;

	public ClassSessionGenerator(JdbcTemplate jdbc, GymSettingsQueryService gymSettingsQueryService,
			BranchQueryService branchQueryService, ClassesProperties properties, Clock clock) {
		this.jdbc = jdbc;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.branchQueryService = branchQueryService;
		this.properties = properties;
		this.clock = clock;
	}

	/** Sesiones de un horario recien creado. Devuelve cuantas se crearon. */
	@Transactional
	public int generateFor(UUID scheduleId) {
		ZonedDateTime now = now();
		return jdbc.query(SELECT_SCHEDULE + " WHERE id = ? AND status = 'ACTIVE'", ROW, scheduleId).stream()
				.mapToInt(s -> generate(s, now)).sum();
	}

	/**
	 * Todos los horarios activos y vigentes de sedes activas (tarea diaria y
	 * al arrancar). Devuelve cuantas sesiones nuevas se crearon.
	 */
	@Transactional
	public int generateAll() {
		ZonedDateTime now = now();
		List<ScheduleRow> schedules = jdbc.query(SELECT_SCHEDULE
				+ " WHERE status = 'ACTIVE' AND (valid_until IS NULL OR valid_until >= ?)", ROW, now.toLocalDate());
		Set<UUID> activeBranches = branchQueryService
				.summariesOf(schedules.stream().map(ScheduleRow::branchId).distinct().toList()).stream()
				.filter(BranchSummary::active).map(BranchSummary::id).collect(Collectors.toSet());
		return schedules.stream().filter(s -> activeBranches.contains(s.branchId())).mapToInt(s -> generate(s, now))
				.sum();
	}

	private int generate(ScheduleRow s, ZonedDateTime now) {
		// Si alguien esta cancelando este horario, se espera a que termine; si
		// quedo cancelado, no se generan sesiones. (Quien cancela usa FOR UPDATE.)
		if (jdbc.queryForList("SELECT 1 FROM class_schedules WHERE id = ? AND status = 'ACTIVE' FOR SHARE",
				Integer.class, s.id()).isEmpty()) {
			return 0;
		}
		int created = 0;
		for (ZonedDateTime start : SessionCalendar.upcomingStarts(s.dayOfWeek(), s.startTime(), s.validFrom(),
				s.validUntil(), now, properties.sessionsAheadWeeks())) {
			created += jdbc.update("""
					INSERT INTO class_sessions (schedule_id, class_type_id, branch_id, instructor_user_id, starts_at,
					                            ends_at, capacity)
					VALUES (?, ?, ?, ?, ?, ?, ?)
					ON CONFLICT ON CONSTRAINT sessions_schedule_start_uq DO NOTHING""", s.id(), s.classTypeId(),
					s.branchId(), s.instructorUserId(), Timestamp.from(start.toInstant()),
					Timestamp.from(start.plusMinutes(s.durationMinutes()).toInstant()), s.capacity());
		}
		return created;
	}

	private ZonedDateTime now() {
		ZoneId zone = gymSettingsQueryService.gymZone();
		return ZonedDateTime.now(clock.withZone(zone));
	}

	private static final RowMapper<ScheduleRow> ROW = (rs, i) -> new ScheduleRow(rs.getObject("id", UUID.class),
			rs.getObject("class_type_id", UUID.class), rs.getObject("branch_id", UUID.class),
			rs.getObject("instructor_user_id", UUID.class), rs.getInt("day_of_week"),
			rs.getObject("start_time", LocalTime.class), rs.getInt("duration_minutes"), rs.getInt("capacity"),
			rs.getObject("valid_from", LocalDate.class), rs.getObject("valid_until", LocalDate.class));

	private record ScheduleRow(UUID id, UUID classTypeId, UUID branchId, UUID instructorUserId, int dayOfWeek,
			LocalTime startTime, int durationMinutes, int capacity, LocalDate validFrom, LocalDate validUntil) {
	}

}
