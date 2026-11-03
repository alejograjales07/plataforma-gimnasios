package co.gymplatform.classes.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.fasterxml.jackson.annotation.JsonFormat;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.classes.application.ClassSessionAdminService.Cancelled;
import co.gymplatform.classes.domain.ClassNewsText;
import co.gymplatform.gymmanagement.application.AccessControl;
import co.gymplatform.gymmanagement.application.BranchQueryService;
import co.gymplatform.gymmanagement.application.BranchQueryService.BranchSummary;
import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.gymmanagement.domain.Permissions;
import co.gymplatform.shared.audit.AuditLogService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.error.ResourceNotFoundException;
import co.gymplatform.social.application.NewsService;
import co.gymplatform.social.domain.NewsSource;

/**
 * Horarios semanales de clases grupales (Diseno 07, seccion 2).
 *
 * - Los administra classes.manage EN LA SEDE: un administrador de sede
 *   solo programa en la suya; el administrador general, en cualquiera.
 * - La hora es la local del gimnasio (America/Bogota para Imperial).
 * - El instructor es opcional, pero si se indica debe estar aprobado en esa sede.
 * - Nunca dos horarios identicos vigentes a la vez (evita noticias duplicadas
 *   por un doble clic).
 * - Al crearlo se generan sus sesiones y se publica UNA noticia automatica
 *   para todos los miembros (origen CLASS_OPENED, referencia = horario).
 */
@Service
public class ClassScheduleService {

	private static final String SELECT_VIEW = """
			SELECT s.id, s.class_type_id, t.name AS type_name, s.branch_id, s.instructor_user_id, s.day_of_week,
			       s.start_time, s.duration_minutes, s.capacity, s.valid_from, s.valid_until, s.status, s.created_at
			FROM class_schedules s JOIN class_types t ON t.id = s.class_type_id
			""";

	private final JdbcTemplate jdbc;
	private final AccessControl accessControl;
	private final BranchQueryService branchQueryService;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final ClassTypeService classTypeService;
	private final InstructorQueryService instructorQueryService;
	private final ClassSessionGenerator classSessionGenerator;
	private final ClassSessionAdminService classSessionAdminService;
	private final NewsService newsService;
	private final AuditLogService auditLogService;
	private final Clock clock;

	public ClassScheduleService(JdbcTemplate jdbc, AccessControl accessControl, BranchQueryService branchQueryService,
			GymSettingsQueryService gymSettingsQueryService, ClassTypeService classTypeService,
			InstructorQueryService instructorQueryService, ClassSessionGenerator classSessionGenerator,
			ClassSessionAdminService classSessionAdminService, NewsService newsService,
			AuditLogService auditLogService, Clock clock) {
		this.jdbc = jdbc;
		this.accessControl = accessControl;
		this.branchQueryService = branchQueryService;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.classTypeService = classTypeService;
		this.instructorQueryService = instructorQueryService;
		this.classSessionGenerator = classSessionGenerator;
		this.classSessionAdminService = classSessionAdminService;
		this.newsService = newsService;
		this.auditLogService = auditLogService;
		this.clock = clock;
	}

	@Transactional
	public ScheduleView create(UUID actorId, NewSchedule cmd) {
		accessControl.requireInBranch(actorId, Permissions.CLASSES_MANAGE, cmd.branchId());
		requireActiveBranch(cmd.branchId());
		String typeName = classTypeService.requireActive(cmd.classTypeId());
		if (cmd.instructorUserId() != null
				&& !instructorQueryService.isApprovedAt(cmd.instructorUserId(), cmd.branchId())) {
			throw new BusinessRuleException("INSTRUCTOR_NOT_APPROVED", "Instructor no autorizado",
					"Esa persona no es un instructor aprobado en esta sede.");
		}
		LocalDate today = LocalDate.now(clock.withZone(gymSettingsQueryService.gymZone()));
		LocalDate validFrom = cmd.validFrom() == null ? today : cmd.validFrom();
		if (validFrom.isBefore(today)) {
			throw new BusinessRuleException("VALID_FROM_IN_PAST", "Fecha no válida",
					"El horario no puede empezar en una fecha pasada.");
		}
		if (cmd.validUntil() != null && cmd.validUntil().isBefore(validFrom)) {
			throw new BusinessRuleException("VALIDITY_INVALID", "Fechas no válidas",
					"La fecha final no puede ser anterior a la fecha de inicio.");
		}
		LocalTime startTime = cmd.startTime().truncatedTo(ChronoUnit.MINUTES);

		// Dos administradores (o un doble clic) creando a la vez en la misma sede: uno espera al otro.
		jdbc.queryForObject("SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtextextended(?, 0))) AS l",
				Integer.class, "class_schedules:" + cmd.branchId());
		Boolean duplicate = jdbc.queryForObject("""
				SELECT EXISTS (SELECT 1 FROM class_schedules
				               WHERE branch_id = ? AND class_type_id = ? AND day_of_week = ? AND start_time = ?
				                 AND status = 'ACTIVE'
				                 AND (valid_until IS NULL OR valid_until >= ?)
				                 AND (?::date IS NULL OR valid_from <= ?::date))""", Boolean.class, cmd.branchId(),
				cmd.classTypeId(), cmd.dayOfWeek(), startTime, validFrom, cmd.validUntil(), cmd.validUntil());
		if (Boolean.TRUE.equals(duplicate)) {
			throw new ConflictException("SCHEDULE_DUPLICATE", "Horario repetido",
					"Ya existe ese mismo horario para esta actividad en esta sede.");
		}

		Instant now = clock.instant();
		UUID id = jdbc.queryForObject("""
				INSERT INTO class_schedules (class_type_id, branch_id, instructor_user_id, day_of_week, start_time,
				                             duration_minutes, capacity, valid_from, valid_until, created_by,
				                             created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""", UUID.class, cmd.classTypeId(),
				cmd.branchId(), cmd.instructorUserId(), cmd.dayOfWeek(), startTime, cmd.durationMinutes(),
				cmd.capacity(), validFrom, cmd.validUntil(), actorId, Timestamp.from(now), Timestamp.from(now));

		Map<String, Object> after = new LinkedHashMap<>();
		after.put("classType", typeName);
		after.put("dayOfWeek", cmd.dayOfWeek());
		after.put("startTime", startTime.toString());
		after.put("durationMinutes", cmd.durationMinutes());
		after.put("capacity", cmd.capacity());
		after.put("validFrom", validFrom.toString());
		after.put("validUntil", cmd.validUntil() == null ? null : cmd.validUntil().toString());
		auditLogService.record(actorId, "CLASS_SCHEDULE_CREATED", "class_schedule", id, cmd.branchId(), null, after);

		classSessionGenerator.generateFor(id);
		ScheduleView view = enrich(jdbc.query(SELECT_VIEW + " WHERE s.id = ?", ROW, id)).get(0);
		newsService.publishSystemNews(NewsSource.CLASS_OPENED, id, cmd.branchId(), ClassNewsText.title(typeName),
				ClassNewsText.body(view.dayOfWeek(), view.startTime(), view.branchName(), view.instructorName(),
						view.capacity(), view.validFrom(), view.validUntil(), today));
		return view;
	}

	/**
	 * Cancela un horario completo (la clase deja de dictarse): no genera mas
	 * sesiones, se cancelan sus sesiones futuras con sus reservas y se retira
	 * la noticia "Nueva clase". Una sesion que ya empezo se deja como esta.
	 */
	@Transactional
	public ScheduleCancellation cancel(UUID actorId, UUID scheduleId, String reason) {
		List<Map<String, Object>> found = jdbc.queryForList(
				"SELECT branch_id, status FROM class_schedules WHERE id = ? FOR UPDATE", scheduleId);
		if (found.isEmpty()) {
			throw new ResourceNotFoundException("SCHEDULE_NOT_FOUND", "Horario no encontrado",
					"No existe un horario con ese identificador.");
		}
		UUID branchId = (UUID) found.get(0).get("branch_id");
		accessControl.requireInBranch(actorId, Permissions.CLASSES_MANAGE, branchId);
		if ("CANCELLED".equals(found.get(0).get("status"))) {
			throw new ConflictException("SCHEDULE_CANCELLED", "Horario cancelado", "Este horario ya estaba cancelado.");
		}
		String cleanReason = ClassSessionAdminService.requireReason(reason);
		Instant now = clock.instant();
		jdbc.update("""
				UPDATE class_schedules SET status = 'CANCELLED', cancelled_at = ?, cancelled_by = ?,
				                           cancellation_reason = ?, updated_at = ?
				WHERE id = ?""", Timestamp.from(now), actorId, cleanReason, Timestamp.from(now), scheduleId);
		Cancelled cancelled = classSessionAdminService.cancelFutureSessionsOf(scheduleId, actorId, cleanReason, now);
		newsService.withdrawSystemNews(NewsSource.CLASS_OPENED, scheduleId, cleanReason);

		Map<String, Object> after = new LinkedHashMap<>();
		after.put("reason", cleanReason);
		after.put("cancelledSessions", cancelled.sessions());
		after.put("cancelledReservations", cancelled.reservations());
		auditLogService.record(actorId, "CLASS_SCHEDULE_CANCELLED", "class_schedule", scheduleId, branchId, null, after);
		return new ScheduleCancellation(enrich(jdbc.query(SELECT_VIEW + " WHERE s.id = ?", ROW, scheduleId)).get(0),
				cancelled.sessions(), cancelled.reservations());
	}

	/** Panel: todos los horarios de una sede (tambien los cancelados), por dia y hora. */
	@Transactional(readOnly = true)
	public List<ScheduleView> listByBranch(UUID actorId, UUID branchId) {
		accessControl.requireInBranch(actorId, Permissions.CLASSES_MANAGE, branchId);
		return enrich(jdbc.query(SELECT_VIEW + """
				 WHERE s.branch_id = ?
				ORDER BY s.status, s.day_of_week, s.start_time, t.name""", ROW, branchId));
	}

	private List<ScheduleView> enrich(List<ScheduleView> rows) {
		Map<UUID, String> branchNames = branchQueryService
				.summariesOf(rows.stream().map(ScheduleView::branchId).distinct().toList()).stream()
				.collect(Collectors.toMap(BranchSummary::id, BranchSummary::name));
		Map<UUID, String> instructors = instructorQueryService.namesOf(
				rows.stream().map(ScheduleView::instructorUserId).filter(id -> id != null).distinct().toList());
		return rows.stream().map(r -> r.with(branchNames.get(r.branchId()),
				r.instructorUserId() == null ? null : instructors.get(r.instructorUserId()))).toList();
	}

	private void requireActiveBranch(UUID branchId) {
		List<BranchSummary> branch = branchQueryService.summariesOf(List.of(branchId));
		if (branch.isEmpty()) {
			throw new ResourceNotFoundException("BRANCH_NOT_FOUND", "Sede no encontrada",
					"No existe una sede con ese identificador.");
		}
		if (!branch.get(0).active()) {
			throw new BusinessRuleException("BRANCH_INACTIVE", "Sede inactiva", "No se programan clases en una sede inactiva.");
		}
	}

	private static final RowMapper<ScheduleView> ROW = (rs, i) -> new ScheduleView(rs.getObject("id", UUID.class),
			rs.getObject("class_type_id", UUID.class), rs.getString("type_name"), rs.getObject("branch_id", UUID.class),
			null, rs.getObject("instructor_user_id", UUID.class), null, rs.getInt("day_of_week"),
			rs.getObject("start_time", LocalTime.class), rs.getInt("duration_minutes"), rs.getInt("capacity"),
			rs.getObject("valid_from", LocalDate.class), rs.getObject("valid_until", LocalDate.class),
			rs.getString("status"), rs.getTimestamp("created_at").toInstant());

	public record ScheduleCancellation(ScheduleView schedule, int cancelledSessions, int cancelledReservations) {
	}

	/** Datos para crear un horario. validFrom nulo = desde hoy; validUntil nulo = sin fecha final. */
	public record NewSchedule(UUID classTypeId, UUID branchId, UUID instructorUserId, int dayOfWeek,
			LocalTime startTime, int durationMinutes, int capacity, LocalDate validFrom, LocalDate validUntil) {
	}

	/** dayOfWeek: 1 = lunes ... 7 = domingo. startTime: hora local del gimnasio, "HH:mm". */
	public record ScheduleView(UUID id, UUID classTypeId, String classTypeName, UUID branchId, String branchName,
			UUID instructorUserId, String instructorName, int dayOfWeek,
			@JsonFormat(pattern = "HH:mm") LocalTime startTime, int durationMinutes,
			int capacity, LocalDate validFrom, LocalDate validUntil, String status, Instant createdAt) {

		ScheduleView with(String branch, String instructor) {
			return new ScheduleView(id, classTypeId, classTypeName, branchId, branch, instructorUserId, instructor,
					dayOfWeek, startTime, durationMinutes, capacity, validFrom, validUntil, status, createdAt);
		}

	}

}
