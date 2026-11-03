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
import co.gymplatform.gymmanagement.application.BranchQueryService;
import co.gymplatform.gymmanagement.application.BranchQueryService.BranchSummary;
import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.gymmanagement.domain.Permissions;
import co.gymplatform.memberships.application.MembershipStatusService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ResourceNotFoundException;

/**
 * Lo que ven los miembros en la seccion Clases: las sesiones de una sede
 * durante 7 dias, con los cupos disponibles. Tambien las canceladas, con su
 * motivo, para que nadie llegue a una clase que no habra.
 *
 * Ver el horario exige membresia vigente (de cualquier sede) o ser personal
 * de clases; reservar (Tarea 8B.4) exige ademas acceso a ESA sede.
 */
@Service
public class ClassCatalogService {

	private static final int DAYS_PER_PAGE = 7;

	private final JdbcTemplate jdbc;
	private final AuthorizationQueryService authorizationQueryService;
	private final MembershipStatusService membershipStatusService;
	private final BranchQueryService branchQueryService;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final InstructorQueryService instructorQueryService;
	private final ClassesProperties properties;
	private final Clock clock;

	public ClassCatalogService(JdbcTemplate jdbc, AuthorizationQueryService authorizationQueryService,
			MembershipStatusService membershipStatusService, BranchQueryService branchQueryService,
			GymSettingsQueryService gymSettingsQueryService, InstructorQueryService instructorQueryService,
			ClassesProperties properties, Clock clock) {
		this.jdbc = jdbc;
		this.authorizationQueryService = authorizationQueryService;
		this.membershipStatusService = membershipStatusService;
		this.branchQueryService = branchQueryService;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.instructorQueryService = instructorQueryService;
		this.properties = properties;
		this.clock = clock;
	}

	/** Sesiones de la sede desde {@code from} (por defecto hoy) durante 7 dias; solo las que no han empezado. */
	@Transactional(readOnly = true)
	public List<SessionView> week(UUID viewerId, UUID branchId, LocalDate from) {
		requireViewer(viewerId);
		String branchName = activeBranchName(branchId);
		ZoneId zone = gymSettingsQueryService.gymZone();
		Instant now = clock.instant();
		LocalDate today = LocalDate.ofInstant(now, zone);
		LocalDate start = from == null || from.isBefore(today) ? today : from;
		if (start.isAfter(today.plusDays(7L * properties.sessionsAheadWeeks()))) {
			throw new BusinessRuleException("DATE_OUT_OF_RANGE", "Fecha fuera de rango",
					"Solo se publican las clases de las próximas " + properties.sessionsAheadWeeks() + " semanas.");
		}
		Instant fromInstant = start.atStartOfDay(zone).toInstant();
		Instant toInstant = start.plusDays(DAYS_PER_PAGE).atStartOfDay(zone).toInstant();

		List<Row> rows = jdbc.query("""
				SELECT s.id, t.name AS type_name, s.instructor_user_id, s.starts_at, s.ends_at, s.capacity,
				       s.reserved_count, s.status, s.cancellation_reason,
				       EXISTS (SELECT 1 FROM class_reservations r
				               WHERE r.session_id = s.id AND r.user_id = ? AND r.status = 'BOOKED') AS reserved_by_me
				FROM class_sessions s JOIN class_types t ON t.id = s.class_type_id
				WHERE s.branch_id = ? AND s.starts_at >= ? AND s.starts_at >= ? AND s.starts_at < ?
				ORDER BY s.starts_at, t.name""", (rs, i) -> {
			Instant startsAt = rs.getTimestamp("starts_at").toInstant();
			Instant endsAt = rs.getTimestamp("ends_at").toInstant();
			int capacity = rs.getInt("capacity");
			return new Row(rs.getObject("instructor_user_id", UUID.class), new SessionView(rs.getObject("id", UUID.class),
					rs.getString("type_name"), branchId, branchName, null, startsAt, endsAt,
					LocalDate.ofInstant(startsAt, zone), LocalTime.ofInstant(startsAt, zone),
					(int) Duration.between(startsAt, endsAt).toMinutes(), capacity,
					capacity - rs.getInt("reserved_count"), rs.getString("status"), rs.getString("cancellation_reason"),
					rs.getBoolean("reserved_by_me"), startsAt.minus(Duration.ofDays(properties.bookingWindowDays()))));
		}, viewerId, branchId, Timestamp.from(now), Timestamp.from(fromInstant), Timestamp.from(toInstant));

		Map<UUID, String> instructors = instructorQueryService.namesOf(
				rows.stream().map(Row::instructorId).filter(id -> id != null).distinct().toList());
		return rows.stream().map(r -> r.view().withInstructorName(
				r.instructorId() == null ? null : instructors.get(r.instructorId()))).toList();
	}

	private void requireViewer(UUID viewerId) {
		boolean staff = authorizationQueryService.hasPermissionAnywhere(viewerId, Permissions.CLASSES_MANAGE)
				|| authorizationQueryService.hasPermissionAnywhere(viewerId, Permissions.CLASSES_ATTENDEES_READ);
		if (!staff) {
			membershipStatusService.requireActiveMember(viewerId);
		}
	}

	private String activeBranchName(UUID branchId) {
		List<BranchSummary> branch = branchQueryService.summariesOf(List.of(branchId));
		if (branch.isEmpty() || !branch.get(0).active()) {
			throw new ResourceNotFoundException("BRANCH_NOT_FOUND", "Sede no encontrada",
					"No existe una sede activa con ese identificador.");
		}
		return branch.get(0).name();
	}

	/**
	 * Una sesion en la seccion Clases. date y startTime: hora local del
	 * gimnasio (lo que se muestra); startsAt y endsAt: instantes exactos.
	 * Del instructor solo se envia el nombre que se muestra.
	 * reservedByMe: quien consulta ya tiene cupo. bookingOpensAt: desde cuando se puede reservar.
	 */
	public record SessionView(UUID id, String classTypeName, UUID branchId, String branchName,
			String instructorName, Instant startsAt,
			Instant endsAt, LocalDate date, @JsonFormat(pattern = "HH:mm") LocalTime startTime, int durationMinutes,
			int capacity, int availableSpots, String status, String cancellationReason, boolean reservedByMe,
			Instant bookingOpensAt) {

		SessionView withInstructorName(String name) {
			return new SessionView(id, classTypeName, branchId, branchName, name, startsAt, endsAt, date,
					startTime, durationMinutes, capacity, availableSpots, status, cancellationReason, reservedByMe,
					bookingOpensAt);
		}

	}

	/** Uso interno: el id del instructor nunca sale en la respuesta. */
	private record Row(UUID instructorId, SessionView view) {
	}

}
