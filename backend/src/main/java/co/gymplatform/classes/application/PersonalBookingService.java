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
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.BranchQueryService;
import co.gymplatform.gymmanagement.application.BranchQueryService.BranchSummary;
import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.identity.application.AccountQueryService;
import co.gymplatform.identity.application.MemberIdentityService;
import co.gymplatform.identity.application.MemberIdentityService.RosterName;
import co.gymplatform.memberships.application.MembershipStatusService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.error.ResourceNotFoundException;

/**
 * Reservas de clases personalizadas (Diseno 07, seccion 4).
 *
 * REQUESTED --(instructor confirma)--> CONFIRMED --(despues de la clase)--> COMPLETED / NO_SHOW
 *     |                                    |
 *     +--- cancelaciones ------------------+--> CANCELLED_BY_MEMBER / _BY_INSTRUCTOR / _BY_GYM
 *
 * - Reserva un miembro con membresia vigente, con acceso a la sede y pagada
 *   hasta el dia de la clase (no hace falta que el plan incluya grupales).
 * - La franja se toma con un UPDATE atomico (OPEN -> BOOKED): nadie mas la toma.
 * - Maximo gym.classes.max-active-reservations reservas personalizadas futuras.
 * - El miembro cancela una solicitud cuando quiera (antes de la clase) y una
 *   CONFIRMADA hasta gym.classes.personal-cancel-before-hours antes.
 * - El instructor confirma, o rechaza/cancela con motivo, antes de la clase.
 * - Toda cancelacion con la clase aun por venir vuelve a abrir la franja.
 * - Una solicitud que nadie confirma antes de la hora se cancela sola.
 * - El pago se acuerda directamente con el instructor (fuera de la app).
 */
@Service
public class PersonalBookingService {

	static final String EXPIRED_REASON = "No fue confirmada a tiempo";
	static final Duration OUTCOME_WINDOW = Duration.ofDays(7);

	private static final String SELECT_VIEW = """
			SELECT b.id, b.slot_id, b.member_id, b.instructor_user_id, b.price_cop_snapshot, b.status,
			       b.cancellation_reason, b.created_at, s.branch_id, s.starts_at, s.ends_at,
			       p.instructor_type, p.display_name, r.score AS my_rating
			FROM personal_bookings b
			JOIN instructor_slots s ON s.id = b.slot_id
			JOIN instructor_profiles p ON p.user_id = b.instructor_user_id
			LEFT JOIN instructor_ratings r ON r.booking_id = b.id
			""";

	private final JdbcTemplate jdbc;
	private final MembershipStatusService membershipStatusService;
	private final InstructorSlotService slotService;
	private final InstructorQueryService instructorQueryService;
	private final BranchQueryService branchQueryService;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final AccountQueryService accountQueryService;
	private final MemberIdentityService memberIdentityService;
	private final ClassRules properties;
	private final PersonalClassNotifier personalClassNotifier;
	private final Clock clock;

	public PersonalBookingService(JdbcTemplate jdbc, MembershipStatusService membershipStatusService,
			InstructorSlotService slotService, InstructorQueryService instructorQueryService,
			BranchQueryService branchQueryService, GymSettingsQueryService gymSettingsQueryService,
			AccountQueryService accountQueryService, MemberIdentityService memberIdentityService,
			ClassRules properties, PersonalClassNotifier personalClassNotifier, Clock clock) {
		this.jdbc = jdbc;
		this.membershipStatusService = membershipStatusService;
		this.slotService = slotService;
		this.instructorQueryService = instructorQueryService;
		this.branchQueryService = branchQueryService;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.accountQueryService = accountQueryService;
		this.memberIdentityService = memberIdentityService;
		this.properties = properties;
		this.personalClassNotifier = personalClassNotifier;
		this.clock = clock;
	}

	// ---------------------------------------------------------------- miembro

	@Transactional
	public MemberBooking request(UUID memberId, UUID slotId) {
		List<Map<String, Object>> found = jdbc.queryForList(
				"SELECT instructor_user_id, branch_id, starts_at, status, price_cop FROM instructor_slots WHERE id = ?",
				slotId);
		if (found.isEmpty()) {
			throw slotNotFound();
		}
		Map<String, Object> slot = found.get(0);
		UUID instructorId = (UUID) slot.get("instructor_user_id");
		UUID branchId = (UUID) slot.get("branch_id");
		Instant startsAt = ((Timestamp) slot.get("starts_at")).toInstant();
		Instant now = clock.instant();
		// Un instructor revocado en esa sede: su franja ya no existe para los miembros.
		if (!instructorQueryService.isApprovedAt(instructorId, branchId)) {
			throw slotNotFound();
		}
		if (memberId.equals(instructorId)) {
			throw new BusinessRuleException("CANNOT_BOOK_OWN_SLOT", "Es tu franja", "No puedes reservar tu propia franja.");
		}
		if (!startsAt.isAfter(now)) {
			throw new BusinessRuleException("SLOT_STARTED", "La clase ya empezó",
					"Solo se reservan franjas que aún no han empezado.");
		}
		if (!"OPEN".equals(slot.get("status"))) {
			throw slotTaken();
		}
		membershipStatusService.requirePersonalClassAccess(memberId, branchId,
				LocalDate.ofInstant(startsAt, gymSettingsQueryService.gymZone()));

		// Las reservas de una misma persona se procesan de una en una.
		jdbc.queryForObject("SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtextextended(?, 0))) AS l",
				Integer.class, "personal_bookings:" + memberId);
		Integer active = jdbc.queryForObject("""
				SELECT count(*) FROM personal_bookings b JOIN instructor_slots s ON s.id = b.slot_id
				WHERE b.member_id = ? AND b.status IN ('REQUESTED', 'CONFIRMED') AND s.starts_at > ?""", Integer.class,
				memberId, Timestamp.from(now));
		if (active != null && active >= properties.maxActiveReservations()) {
			throw new BusinessRuleException("MAX_ACTIVE_PERSONAL_BOOKINGS", "Límite de reservas",
					"Puedes tener hasta " + properties.maxActiveReservations()
							+ " clases personalizadas pendientes a la vez.");
		}
		// La franja: una sola instruccion atomica. De dos solicitudes simultaneas, solo una la obtiene.
		if (jdbc.update("UPDATE instructor_slots SET status = 'BOOKED', updated_at = ? WHERE id = ? AND status = 'OPEN'",
				Timestamp.from(now), slotId) == 0) {
			throw slotTaken();
		}
		UUID id = jdbc.queryForObject("""
				INSERT INTO personal_bookings (slot_id, member_id, instructor_user_id, price_cop_snapshot, created_at,
				                               updated_at)
				VALUES (?, ?, ?, ?, ?, ?) RETURNING id""", UUID.class, slotId, memberId, instructorId,
				slot.get("price_cop"), Timestamp.from(now), Timestamp.from(now));
		personalClassNotifier.requested(id);
		return memberView(memberId, id);
	}

	@Transactional
	public MemberBooking cancelByMember(UUID memberId, UUID bookingId) {
		Map<String, Object> row = lock(bookingId, "b.member_id = ?", memberId);
		String status = (String) row.get("status");
		if (!"REQUESTED".equals(status) && !"CONFIRMED".equals(status)) {
			throw new ConflictException("BOOKING_NOT_ACTIVE", "Reserva no vigente", "Esa reserva ya no está activa.");
		}
		Instant startsAt = ((Timestamp) row.get("starts_at")).toInstant();
		Instant now = clock.instant();
		if (!startsAt.isAfter(now)) {
			throw new BusinessRuleException("SLOT_STARTED", "La clase ya empezó", "La clase ya empezó.");
		}
		if ("CONFIRMED".equals(status)
				&& now.isAfter(startsAt.minus(Duration.ofHours(properties.personalCancelBeforeHours())))) {
			throw new BusinessRuleException("CANCELLATION_TOO_LATE", "Ya no se puede cancelar",
					"Una clase confirmada se cancela hasta " + properties.personalCancelBeforeHours()
							+ " horas antes. Comunícate con el instructor.");
		}
		cancelRow(bookingId, (UUID) row.get("slot_id"), "CANCELLED_BY_MEMBER", memberId, null, startsAt, now);
		personalClassNotifier.cancelledByMember(bookingId);
		return memberView(memberId, bookingId);
	}

	/** Mis clases personalizadas: las proximas y las de los ultimos dias (para calificar). */
	@Transactional(readOnly = true)
	public List<MemberBooking> memberBookings(UUID memberId) {
		Instant since = clock.instant().minus(Duration.ofDays(properties.ratingWindowDays()));
		return toMemberViews(jdbc.query(SELECT_VIEW + " WHERE b.member_id = ? AND s.ends_at > ? ORDER BY s.starts_at, b.id",
				ROW, memberId, Timestamp.from(since)));
	}

	// ------------------------------------------------------------- instructor

	@Transactional
	public InstructorBooking confirm(UUID instructorId, UUID bookingId) {
		Map<String, Object> row = lock(bookingId, "b.instructor_user_id = ?", instructorId);
		if (!"REQUESTED".equals(row.get("status"))) {
			throw new ConflictException("BOOKING_NOT_REQUESTED", "Ya respondida",
					"Solo se confirma una solicitud pendiente.");
		}
		Instant startsAt = ((Timestamp) row.get("starts_at")).toInstant();
		Instant now = clock.instant();
		if (!startsAt.isAfter(now)) {
			throw new BusinessRuleException("SLOT_STARTED", "La clase ya empezó",
					"Una solicitud se confirma antes de la hora de la clase.");
		}
		slotService.requireInstructorAt(instructorId, (UUID) row.get("branch_id"));
		jdbc.update("UPDATE personal_bookings SET status = 'CONFIRMED', confirmed_at = ?, updated_at = ? WHERE id = ?",
				Timestamp.from(now), Timestamp.from(now), bookingId);
		personalClassNotifier.confirmed(bookingId);
		return instructorView(instructorId, bookingId);
	}

	/** Rechazar una solicitud o cancelar una confirmada. Motivo obligatorio; antes de la clase. */
	@Transactional
	public InstructorBooking cancelByInstructor(UUID instructorId, UUID bookingId, String reason) {
		Map<String, Object> row = lock(bookingId, "b.instructor_user_id = ?", instructorId);
		String status = (String) row.get("status");
		if (!"REQUESTED".equals(status) && !"CONFIRMED".equals(status)) {
			throw new ConflictException("BOOKING_NOT_ACTIVE", "Reserva no vigente", "Esa reserva ya no está activa.");
		}
		Instant startsAt = ((Timestamp) row.get("starts_at")).toInstant();
		Instant now = clock.instant();
		if (!startsAt.isAfter(now)) {
			throw new BusinessRuleException("SLOT_STARTED", "La clase ya empezó",
					"Después de la hora de la clase, marca si se realizó o si el miembro no asistió.");
		}
		String cleanReason = ClassSessionAdminService.requireReason(reason);
		cancelRow(bookingId, (UUID) row.get("slot_id"), "CANCELLED_BY_INSTRUCTOR", instructorId, cleanReason, startsAt,
				now);
		personalClassNotifier.cancelledByInstructor(bookingId, "REQUESTED".equals(status), cleanReason);
		return instructorView(instructorId, bookingId);
	}

	/** Despues de la clase: COMPLETED (realizada) o NO_SHOW. Se puede corregir hasta 7 dias despues. */
	@Transactional
	public InstructorBooking markOutcome(UUID instructorId, UUID bookingId, String outcome) {
		if (!"COMPLETED".equals(outcome) && !"NO_SHOW".equals(outcome)) {
			throw new BusinessRuleException("OUTCOME_INVALID", "Valor no válido", "Usa COMPLETED o NO_SHOW.");
		}
		Map<String, Object> row = lock(bookingId, "b.instructor_user_id = ?", instructorId);
		String status = (String) row.get("status");
		if (!List.of("CONFIRMED", "COMPLETED", "NO_SHOW").contains(status)) {
			throw new ConflictException("BOOKING_NOT_CONFIRMED", "Reserva no confirmada",
					"Solo se marca el resultado de una clase confirmada.");
		}
		Instant now = clock.instant();
		if (now.isBefore(((Timestamp) row.get("starts_at")).toInstant())) {
			throw new BusinessRuleException("OUTCOME_TOO_EARLY", "Aún no", "El resultado se marca cuando empieza la clase.");
		}
		if (now.isAfter(((Timestamp) row.get("ends_at")).toInstant().plus(OUTCOME_WINDOW))) {
			throw new BusinessRuleException("OUTCOME_CLOSED", "Ya no se puede cambiar",
					"El resultado se marca o corrige hasta 7 días después de la clase.");
		}
		Boolean rated = jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM instructor_ratings WHERE booking_id = ?)",
				Boolean.class, bookingId);
		if (Boolean.TRUE.equals(rated)) {
			throw new ConflictException("BOOKING_ALREADY_RATED", "Ya calificada",
					"El miembro ya calificó esta clase; el resultado no se puede cambiar.");
		}
		jdbc.update("UPDATE personal_bookings SET status = ?, outcome_at = ?, updated_at = ? WHERE id = ?", outcome,
				Timestamp.from(now), Timestamp.from(now), bookingId);
		if ("COMPLETED".equals(outcome)) {
			personalClassNotifier.completed(bookingId, properties.ratingWindowDays());
		}
		return instructorView(instructorId, bookingId);
	}

	/** Mis reservas como instructor: las proximas y las de la ultima semana (para marcar el resultado). */
	@Transactional(readOnly = true)
	public List<InstructorBooking> instructorBookings(UUID instructorId) {
		Instant since = clock.instant().minus(OUTCOME_WINDOW);
		return toInstructorViews(jdbc.query(
				SELECT_VIEW + " WHERE b.instructor_user_id = ? AND s.ends_at > ? ORDER BY s.starts_at, b.id", ROW,
				instructorId, Timestamp.from(since)));
	}

	// ----------------------------------------------------------------- sistema

	/** Cancela las solicitudes que nadie confirmo antes de la hora de la clase. Devuelve cuantas. */
	@Transactional
	public int expireUnconfirmed() {
		Instant now = clock.instant();
		List<Map<String, Object>> expired = jdbc.queryForList("""
				UPDATE personal_bookings b
				SET status = 'CANCELLED_BY_GYM', cancelled_at = ?, cancellation_reason = ?, updated_at = ?
				FROM instructor_slots s
				WHERE s.id = b.slot_id AND b.status = 'REQUESTED' AND s.starts_at <= ?
				RETURNING b.id, b.slot_id""", Timestamp.from(now), EXPIRED_REASON, Timestamp.from(now),
				Timestamp.from(now));
		for (Map<String, Object> row : expired) {
			jdbc.update("UPDATE instructor_slots SET status = 'OPEN', updated_at = ? WHERE id = ? AND status = 'BOOKED'",
					Timestamp.from(now), row.get("slot_id"));
			personalClassNotifier.expired((UUID) row.get("id"));
		}
		return expired.size();
	}

	// ---------------------------------------------------------------- ayudas

	/** Bloquea la reserva si pertenece a quien llama (si no, 404: no se confirma que exista). */
	private Map<String, Object> lock(UUID bookingId, String ownerCondition, UUID ownerId) {
		List<Map<String, Object>> found = jdbc.queryForList("""
				SELECT b.status, b.slot_id, s.branch_id, s.starts_at, s.ends_at
				FROM personal_bookings b JOIN instructor_slots s ON s.id = b.slot_id
				WHERE b.id = ? AND %s FOR UPDATE OF b, s""".formatted(ownerCondition), bookingId, ownerId);
		if (found.isEmpty()) {
			throw new ResourceNotFoundException("BOOKING_NOT_FOUND", "Reserva no encontrada",
					"No existe una reserva tuya con ese identificador.");
		}
		return found.get(0);
	}

	/** Cancela la reserva y, si la clase aun no empieza, vuelve a abrir la franja. */
	private void cancelRow(UUID bookingId, UUID slotId, String status, UUID by, String reason, Instant startsAt,
			Instant now) {
		jdbc.update("""
				UPDATE personal_bookings SET status = ?, cancelled_at = ?, cancelled_by = ?, cancellation_reason = ?,
				                             updated_at = ?
				WHERE id = ?""", status, Timestamp.from(now), by, reason, Timestamp.from(now), bookingId);
		if (startsAt.isAfter(now)) {
			jdbc.update("UPDATE instructor_slots SET status = 'OPEN', updated_at = ? WHERE id = ? AND status = 'BOOKED'",
					Timestamp.from(now), slotId);
		}
	}

	private MemberBooking memberView(UUID memberId, UUID bookingId) {
		return toMemberViews(jdbc.query(SELECT_VIEW + " WHERE b.id = ? AND b.member_id = ?", ROW, bookingId, memberId))
				.get(0);
	}

	private InstructorBooking instructorView(UUID instructorId, UUID bookingId) {
		return toInstructorViews(
				jdbc.query(SELECT_VIEW + " WHERE b.id = ? AND b.instructor_user_id = ?", ROW, bookingId, instructorId))
				.get(0);
	}

	private List<MemberBooking> toMemberViews(List<Row> rows) {
		ZoneId zone = gymSettingsQueryService.gymZone();
		Map<UUID, String> branches = branchNames(rows);
		Map<UUID, String> aliases = accountQueryService
				.aliasesOf(rows.stream().map(Row::instructorId).distinct().toList());
		Duration cancelWindow = Duration.ofHours(properties.personalCancelBeforeHours());
		Duration ratingWindow = Duration.ofDays(properties.ratingWindowDays());
		Instant now = clock.instant();
		return rows.stream().map(r -> {
			String alias = aliases.get(r.instructorId());
			Instant cancellableUntil = switch (r.status()) {
				case "REQUESTED" -> r.startsAt();
				case "CONFIRMED" -> r.startsAt().minus(cancelWindow);
				default -> null;
			};
			boolean canRate = "COMPLETED".equals(r.status()) && r.myRating() == null
					&& !now.isAfter(r.endsAt().plus(ratingWindow));
			return new MemberBooking(r.id(), r.slotId(), alias, r.displayName() == null ? alias : r.displayName(),
					"EXTERNAL".equals(r.instructorType()) ? "Instructor externo" : "Instructor del gimnasio",
					r.branchId(), branches.get(r.branchId()), LocalDate.ofInstant(r.startsAt(), zone),
					LocalTime.ofInstant(r.startsAt(), zone), (int) Duration.between(r.startsAt(), r.endsAt()).toMinutes(),
					r.startsAt(), r.priceCop(), r.status(), r.cancellationReason(), cancellableUntil,
					InstructorSlotService.PAYMENT_NOTICE, r.createdAt(), r.myRating(), canRate);
		}).toList();
	}

	private List<InstructorBooking> toInstructorViews(List<Row> rows) {
		ZoneId zone = gymSettingsQueryService.gymZone();
		Map<UUID, String> branches = branchNames(rows);
		Map<UUID, RosterName> names = memberIdentityService
				.rosterNamesOf(rows.stream().map(Row::memberId).distinct().toList());
		return rows.stream().map(r -> {
			RosterName name = names.get(r.memberId());
			return new InstructorBooking(r.id(), r.slotId(), name == null ? null : name.alias(),
					name == null ? null : name.fullName(), r.branchId(), branches.get(r.branchId()),
					LocalDate.ofInstant(r.startsAt(), zone), LocalTime.ofInstant(r.startsAt(), zone),
					(int) Duration.between(r.startsAt(), r.endsAt()).toMinutes(), r.startsAt(), r.priceCop(),
					r.status(), r.cancellationReason(), r.createdAt());
		}).toList();
	}

	private Map<UUID, String> branchNames(List<Row> rows) {
		return branchQueryService.summariesOf(rows.stream().map(Row::branchId).distinct().toList()).stream()
				.collect(Collectors.toMap(BranchSummary::id, BranchSummary::name));
	}

	private static final RowMapper<Row> ROW = (rs, i) -> new Row(
			rs.getObject("id", UUID.class), rs.getObject("slot_id", UUID.class), rs.getObject("member_id", UUID.class),
			rs.getObject("instructor_user_id", UUID.class), rs.getLong("price_cop_snapshot"), rs.getString("status"),
			rs.getString("cancellation_reason"), rs.getTimestamp("created_at").toInstant(),
			rs.getObject("branch_id", UUID.class), rs.getTimestamp("starts_at").toInstant(),
			rs.getTimestamp("ends_at").toInstant(), rs.getString("instructor_type"), rs.getString("display_name"),
			rs.getObject("my_rating") == null ? null : rs.getInt("my_rating"));

	private static ResourceNotFoundException slotNotFound() {
		return new ResourceNotFoundException("SLOT_NOT_FOUND", "Franja no encontrada",
				"No existe una franja disponible con ese identificador.");
	}

	private static ConflictException slotTaken() {
		return new ConflictException("SLOT_NOT_AVAILABLE", "Franja no disponible",
				"Esa franja ya fue reservada o cancelada.");
	}

	/** Uso interno: los ids de las personas nunca salen en las respuestas. */
	private record Row(UUID id, UUID slotId, UUID memberId, UUID instructorId, long priceCop, String status,
			String cancellationReason, Instant createdAt, UUID branchId, Instant startsAt, Instant endsAt,
			String instructorType, String instructorDisplayName, Integer myRating) {

		String displayName() {
			return instructorDisplayName;
		}

	}

	/**
	 * Lo que ve el miembro. cancellableUntil: ultimo momento para cancelar
	 * (nulo si ya no esta activa). paymentNotice: el pago es con el instructor.
	 * myRating: mi calificacion (1-5) o nulo; canRate: aun puedo calificarla.
	 */
	public record MemberBooking(UUID id, UUID slotId, String instructorAlias, String instructorName,
			String instructorTypeLabel, UUID branchId, String branchName, LocalDate date,
			@JsonFormat(pattern = "HH:mm") LocalTime startTime, int durationMinutes, Instant startsAt, long priceCop,
			String status, String cancellationReason, Instant cancellableUntil, String paymentNotice,
			Instant requestedAt, Integer myRating, boolean canRate) {
	}

	/** Lo que ve el instructor: alias y nombre del miembro, nunca documento ni telefono. */
	public record InstructorBooking(UUID id, UUID slotId, String memberAlias, String memberName, UUID branchId,
			String branchName, LocalDate date, @JsonFormat(pattern = "HH:mm") LocalTime startTime, int durationMinutes,
			Instant startsAt, long priceCop, String status, String cancellationReason, Instant requestedAt) {
	}

}
