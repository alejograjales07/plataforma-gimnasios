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
import java.util.stream.Collectors;

import com.fasterxml.jackson.annotation.JsonFormat;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.BranchQueryService;
import co.gymplatform.gymmanagement.application.BranchQueryService.BranchSummary;
import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.memberships.application.MembershipStatusService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.error.ResourceNotFoundException;

/**
 * Reservas de cupos en clases grupales (Diseno 07, seccion 2.2).
 *
 * - Reserva quien tenga membresia vigente con clases grupales y acceso a la
 *   sede, pagada al menos hasta el dia de la clase.
 * - Solo clases que no han empezado y que empiezan dentro de los proximos
 *   gym.classes.booking-window-days dias.
 * - Maximo gym.classes.max-active-reservations reservas futuras por persona.
 * - SIN SOBREVENTA: el cupo se toma con un solo UPDATE condicionado
 *   (reserved_count < capacity). La base de datos bloquea la fila de la
 *   sesion, asi que de dos reservas simultaneas por el ultimo cupo solo una
 *   lo obtiene. Ademas, la restriccion sessions_no_overbooking lo garantiza.
 * - Cancelar libera el cupo; solo hasta gym.classes.cancel-before-hours antes.
 */
@Service
public class ClassReservationService {

	private final JdbcTemplate jdbc;
	private final MembershipStatusService membershipStatusService;
	private final BranchQueryService branchQueryService;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final ClassRules properties;
	private final Clock clock;

	public ClassReservationService(JdbcTemplate jdbc, MembershipStatusService membershipStatusService,
			BranchQueryService branchQueryService, GymSettingsQueryService gymSettingsQueryService,
			ClassRules properties, Clock clock) {
		this.jdbc = jdbc;
		this.membershipStatusService = membershipStatusService;
		this.branchQueryService = branchQueryService;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.properties = properties;
		this.clock = clock;
	}

	@Transactional
	public ReservationView reserve(UUID userId, UUID sessionId) {
		ZoneId zone = gymSettingsQueryService.gymZone();
		Instant now = clock.instant();
		List<Map<String, Object>> found = jdbc.queryForList(
				"SELECT branch_id, starts_at, status FROM class_sessions WHERE id = ?", sessionId);
		if (found.isEmpty()) {
			throw sessionNotFound();
		}
		Map<String, Object> session = found.get(0);
		Instant startsAt = ((Timestamp) session.get("starts_at")).toInstant();
		if ("CANCELLED".equals(session.get("status"))) {
			throw new ConflictException("SESSION_CANCELLED", "Clase cancelada", "Esta clase fue cancelada.");
		}
		if (!startsAt.isAfter(now)) {
			throw new BusinessRuleException("SESSION_STARTED", "La clase ya empezó",
					"Solo se reservan clases que aún no han empezado.");
		}
		if (startsAt.isAfter(now.plus(Duration.ofDays(properties.bookingWindowDays())))) {
			throw new BusinessRuleException("BOOKING_NOT_OPEN", "Reservas aún cerradas",
					"Las reservas se abren " + properties.bookingWindowDays() + " días antes de la clase.");
		}
		membershipStatusService.requireGroupClassAccess(userId, (UUID) session.get("branch_id"),
				LocalDate.ofInstant(startsAt, zone));

		// Las reservas de una misma persona se procesan de una en una (doble clic, varios dispositivos).
		jdbc.queryForObject("SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtextextended(?, 0))) AS l",
				Integer.class, "class_reservations:" + userId);
		// Se revisa ANTES de insertar: violar el indice unico abortaria la transaccion.
		Boolean already = jdbc.queryForObject("""
				SELECT EXISTS (SELECT 1 FROM class_reservations WHERE session_id = ? AND user_id = ? AND status = 'BOOKED')""",
				Boolean.class, sessionId, userId);
		if (Boolean.TRUE.equals(already)) {
			throw new ConflictException("ALREADY_BOOKED", "Ya reservaste", "Ya tienes un cupo en esta clase.");
		}
		Integer active = jdbc.queryForObject("""
				SELECT count(*) FROM class_reservations r JOIN class_sessions s ON s.id = r.session_id
				WHERE r.user_id = ? AND r.status = 'BOOKED' AND s.status = 'SCHEDULED' AND s.starts_at > ?""",
				Integer.class, userId, Timestamp.from(now));
		if (active != null && active >= properties.maxActiveReservations()) {
			throw new BusinessRuleException("MAX_ACTIVE_RESERVATIONS", "Límite de reservas",
					"Puedes tener hasta " + properties.maxActiveReservations()
							+ " clases reservadas a la vez. Cancela una o espera a tomarla.");
		}

		// El cupo: una sola instruccion atomica.
		int taken = jdbc.update("""
				UPDATE class_sessions SET reserved_count = reserved_count + 1, updated_at = ?
				WHERE id = ? AND status = 'SCHEDULED' AND reserved_count < capacity""", Timestamp.from(now), sessionId);
		if (taken == 0) {
			throw new ConflictException("SESSION_FULL", "Clase llena", "Ya no quedan cupos en esta clase.");
		}
		UUID id = jdbc.queryForObject("""
				INSERT INTO class_reservations (session_id, user_id, created_at) VALUES (?, ?, ?) RETURNING id""",
				UUID.class, sessionId, userId, Timestamp.from(now));
		return find(userId, id);
	}

	@Transactional
	public ReservationView cancel(UUID userId, UUID reservationId) {
		Instant now = clock.instant();
		List<Map<String, Object>> found = jdbc.queryForList("""
				SELECT r.session_id, r.status, s.starts_at
				FROM class_reservations r JOIN class_sessions s ON s.id = r.session_id
				WHERE r.id = ? AND r.user_id = ? FOR UPDATE OF r""", reservationId, userId);
		if (found.isEmpty()) {
			// Tambien si es de otra persona: no se confirma que exista.
			throw reservationNotFound();
		}
		Map<String, Object> row = found.get(0);
		if (!"BOOKED".equals(row.get("status"))) {
			throw new ConflictException("RESERVATION_NOT_ACTIVE", "Reserva no vigente", "Esa reserva ya estaba cancelada.");
		}
		Instant startsAt = ((Timestamp) row.get("starts_at")).toInstant();
		if (now.isAfter(startsAt.minus(Duration.ofHours(properties.cancelBeforeHours())))) {
			throw new BusinessRuleException("CANCELLATION_TOO_LATE", "Ya no se puede cancelar",
					"Las reservas se cancelan hasta " + properties.cancelBeforeHours() + " horas antes de la clase.");
		}
		jdbc.update("UPDATE class_reservations SET status = 'CANCELLED_BY_MEMBER', cancelled_at = ? WHERE id = ?",
				Timestamp.from(now), reservationId);
		jdbc.update("""
				UPDATE class_sessions SET reserved_count = reserved_count - 1, updated_at = ?
				WHERE id = ? AND reserved_count > 0""", Timestamp.from(now), row.get("session_id"));
		return find(userId, reservationId);
	}

	/**
	 * Mis proximas clases (las que aun no terminan), de la mas cercana a la mas
	 * lejana: las reservadas y las que cancelo el gimnasio, con su motivo.
	 */
	@Transactional(readOnly = true)
	public List<ReservationView> upcoming(UUID userId) {
		return query("r.user_id = ? AND r.status IN ('BOOKED', 'CANCELLED_BY_GYM') AND s.ends_at > ?", userId,
				Timestamp.from(clock.instant()));
	}

	private ReservationView find(UUID userId, UUID reservationId) {
		return query("r.id = ? AND r.user_id = ?", reservationId, userId).get(0);
	}

	private List<ReservationView> query(String where, Object... args) {
		ZoneId zone = gymSettingsQueryService.gymZone();
		Duration cancelWindow = Duration.ofHours(properties.cancelBeforeHours());
		List<ReservationView> rows = jdbc.query("""
				SELECT r.id, r.session_id, r.status, r.cancellation_reason AS reservation_reason, r.created_at, t.name AS type_name, s.branch_id,
				       s.starts_at, s.ends_at, s.status AS session_status, s.cancellation_reason
				FROM class_reservations r
				JOIN class_sessions s ON s.id = r.session_id
				JOIN class_types t ON t.id = s.class_type_id
				WHERE %s
				ORDER BY s.starts_at""".formatted(where), (rs, i) -> {
			Instant startsAt = rs.getTimestamp("starts_at").toInstant();
			return new ReservationView(rs.getObject("id", UUID.class), rs.getObject("session_id", UUID.class),
					rs.getString("type_name"), rs.getObject("branch_id", UUID.class), null,
					startsAt, rs.getTimestamp("ends_at").toInstant(), LocalDate.ofInstant(startsAt, zone),
					LocalTime.ofInstant(startsAt, zone), rs.getString("status"), rs.getString("reservation_reason"),
					rs.getString("session_status"),
					rs.getString("cancellation_reason"), startsAt.minus(cancelWindow),
					rs.getTimestamp("created_at").toInstant());
		}, args);
		Map<UUID, String> branchNames = branchQueryService
				.summariesOf(rows.stream().map(ReservationView::branchId).distinct().toList()).stream()
				.collect(Collectors.toMap(BranchSummary::id, BranchSummary::name));
		return rows.stream().map(r -> r.withBranchName(branchNames.get(r.branchId()))).toList();
	}

	private static ResourceNotFoundException sessionNotFound() {
		return new ResourceNotFoundException("SESSION_NOT_FOUND", "Clase no encontrada",
				"No existe una clase con ese identificador.");
	}

	private static ResourceNotFoundException reservationNotFound() {
		return new ResourceNotFoundException("RESERVATION_NOT_FOUND", "Reserva no encontrada",
				"No existe una reserva tuya con ese identificador.");
	}

	/**
	 * Una reserva del propio miembro. cancellationReason: por que el gimnasio
	 * cancelo la reserva (por ejemplo, clase cancelada o membresia anulada).
	 * sessionStatus CANCELLED + motivo: el gimnasio cancelo la clase.
	 * cancellableUntil: ultimo momento para cancelar.
	 */
	public record ReservationView(UUID id, UUID sessionId, String classTypeName, UUID branchId, String branchName,
			Instant startsAt, Instant endsAt, LocalDate date, @JsonFormat(pattern = "HH:mm") LocalTime startTime,
			String status, String cancellationReason, String sessionStatus, String sessionCancellationReason,
			Instant cancellableUntil, Instant reservedAt) {

		ReservationView withBranchName(String name) {
			return new ReservationView(id, sessionId, classTypeName, branchId, name, startsAt, endsAt, date, startTime,
					status, cancellationReason, sessionStatus, sessionCancellationReason, cancellableUntil, reservedAt);
		}

	}

}
