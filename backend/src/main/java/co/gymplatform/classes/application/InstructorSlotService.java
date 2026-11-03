package co.gymplatform.classes.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.fasterxml.jackson.annotation.JsonFormat;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.classes.application.InstructorRatingService.RatingSummary;
import co.gymplatform.gymmanagement.application.AuthorizationQueryService;
import co.gymplatform.gymmanagement.application.BranchQueryService;
import co.gymplatform.gymmanagement.application.BranchQueryService.BranchSummary;
import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.gymmanagement.domain.Permissions;
import co.gymplatform.identity.application.ProfileService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.error.ForbiddenException;
import co.gymplatform.shared.error.ResourceNotFoundException;
import co.gymplatform.shared.text.PlainText;

/**
 * Franjas de disponibilidad de los instructores (Diseno 07, seccion 4).
 *
 * - El instructor publica franjas SOLO en las sedes donde esta aprobado
 *   (instructor.availability.manage en la sede + autorizacion vigente).
 * - Fecha y hora locales del gimnasio; entre 15 minutos y 4 horas; desde
 *   ahora y hasta gym.classes.slots-ahead-days dias.
 * - Un instructor nunca tiene dos franjas que se crucen (se revisa aqui y,
 *   ademas, la base de datos lo impide con slots_no_overlap).
 * - Solo gestiona SUS franjas: las de otro instructor responden 404.
 * - Los miembros ven las franjas libres de un instructor por su alias, con
 *   la tarifa y el aviso de que el pago se acuerda directamente con el.
 */
@Service
public class InstructorSlotService {

	public static final String PAYMENT_NOTICE = "El pago se acuerda directamente con el instructor.";
	static final int MAX_NOTES = 300;

	private static final String SELECT_SLOT = """
			SELECT id, instructor_user_id, branch_id, starts_at, ends_at, price_cop, status, notes, cancellation_reason
			FROM instructor_slots
			""";

	private final JdbcTemplate jdbc;
	private final AuthorizationQueryService authorizationQueryService;
	private final InstructorQueryService instructorQueryService;
	private final BranchQueryService branchQueryService;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final ProfileService profileService;
	private final ClassViewerGuard viewerGuard;
	private final InstructorRatingService ratingService;
	private final ClassesProperties properties;
	private final Clock clock;

	public InstructorSlotService(JdbcTemplate jdbc, AuthorizationQueryService authorizationQueryService,
			InstructorQueryService instructorQueryService, BranchQueryService branchQueryService,
			GymSettingsQueryService gymSettingsQueryService, ProfileService profileService,
			ClassViewerGuard viewerGuard, InstructorRatingService ratingService, ClassesProperties properties,
			Clock clock) {
		this.jdbc = jdbc;
		this.authorizationQueryService = authorizationQueryService;
		this.instructorQueryService = instructorQueryService;
		this.branchQueryService = branchQueryService;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.profileService = profileService;
		this.viewerGuard = viewerGuard;
		this.ratingService = ratingService;
		this.properties = properties;
		this.clock = clock;
	}

	// ------------------------------------------------------------ instructor

	@Transactional
	public SlotView create(UUID instructorId, NewSlot cmd) {
		requireInstructorAt(instructorId, cmd.branchId());
		ZoneId zone = gymSettingsQueryService.gymZone();
		Instant now = clock.instant();
		Instant startsAt = ZonedDateTime.of(cmd.date(), cmd.startTime().withSecond(0).withNano(0), zone).toInstant();
		Instant endsAt = startsAt.plus(Duration.ofMinutes(cmd.durationMinutes()));
		if (!startsAt.isAfter(now)) {
			throw new BusinessRuleException("SLOT_IN_PAST", "Fecha pasada", "La franja debe empezar en el futuro.");
		}
		if (startsAt.isAfter(now.plus(Duration.ofDays(properties.slotsAheadDays())))) {
			throw new BusinessRuleException("SLOT_TOO_FAR", "Fecha muy lejana",
					"Las franjas se publican hasta " + properties.slotsAheadDays() + " días adelante.");
		}
		String notes = PlainText.clean(cmd.notes());
		if (notes != null && notes.length() > MAX_NOTES) {
			throw new BusinessRuleException("TEXT_TOO_LONG", "Nota demasiado larga",
					"La nota admite hasta " + MAX_NOTES + " caracteres.");
		}
		// Las franjas de un mismo instructor se crean de una en una.
		jdbc.queryForObject("SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtextextended(?, 0))) AS l",
				Integer.class, "instructor_slots:" + instructorId);
		// Se revisa ANTES de insertar: violar la restriccion abortaria la transaccion.
		Boolean overlaps = jdbc.queryForObject("""
				SELECT EXISTS (SELECT 1 FROM instructor_slots
				               WHERE instructor_user_id = ? AND status <> 'CANCELLED'
				                 AND tstzrange(starts_at, ends_at, '[)') && tstzrange(?, ?, '[)'))""", Boolean.class,
				instructorId, Timestamp.from(startsAt), Timestamp.from(endsAt));
		if (Boolean.TRUE.equals(overlaps)) {
			throw new ConflictException("SLOT_OVERLAP", "Horario cruzado",
					"Ya tienes otra franja que se cruza con ese horario.");
		}
		UUID id = jdbc.queryForObject("""
				INSERT INTO instructor_slots (instructor_user_id, branch_id, starts_at, ends_at, price_cop, notes,
				                              created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""", UUID.class, instructorId, cmd.branchId(),
				Timestamp.from(startsAt), Timestamp.from(endsAt), cmd.priceCop(), notes, Timestamp.from(now),
				Timestamp.from(now));
		return enrich(jdbc.query(SELECT_SLOT + " WHERE id = ?", ROW, id)).get(0);
	}

	/** Cancela una franja LIBRE propia. Las reservadas se cancelan desde la reserva (Parte 2). */
	@Transactional
	public SlotView cancel(UUID instructorId, UUID slotId, String reason) {
		List<Map<String, Object>> found = jdbc.queryForList(
				"SELECT status, starts_at FROM instructor_slots WHERE id = ? AND instructor_user_id = ? FOR UPDATE",
				slotId, instructorId);
		if (found.isEmpty()) {
			throw slotNotFound();
		}
		if (!"OPEN".equals(found.get(0).get("status"))) {
			throw new ConflictException("SLOT_NOT_OPEN", "Franja no disponible",
					"Solo se cancela una franja libre. Si tiene una reserva, cancela la reserva.");
		}
		String cleanReason = PlainText.clean(reason);
		if (cleanReason != null && cleanReason.length() > ClassSessionAdminService.MAX_REASON) {
			throw new BusinessRuleException("TEXT_TOO_LONG", "Motivo demasiado largo",
					"El motivo admite hasta " + ClassSessionAdminService.MAX_REASON + " caracteres.");
		}
		Instant now = clock.instant();
		jdbc.update("""
				UPDATE instructor_slots SET status = 'CANCELLED', cancelled_at = ?, cancellation_reason = ?, updated_at = ?
				WHERE id = ?""", Timestamp.from(now), cleanReason, Timestamp.from(now), slotId);
		return enrich(jdbc.query(SELECT_SLOT + " WHERE id = ?", ROW, slotId)).get(0);
	}

	/** Mi agenda: mis franjas desde {@code from} (por defecto hoy) hasta el limite de publicacion. */
	@Transactional(readOnly = true)
	public List<SlotView> mine(UUID instructorId, LocalDate from) {
		ZoneId zone = gymSettingsQueryService.gymZone();
		LocalDate today = LocalDate.ofInstant(clock.instant(), zone);
		LocalDate start = from == null ? today : from;
		Instant fromInstant = start.atStartOfDay(zone).toInstant();
		Instant toInstant = today.plusDays(properties.slotsAheadDays() + 1L).atStartOfDay(zone).toInstant();
		return enrich(jdbc.query(SELECT_SLOT + """
				 WHERE instructor_user_id = ? AND starts_at >= ? AND starts_at < ?
				ORDER BY starts_at""", ROW, instructorId, Timestamp.from(fromInstant), Timestamp.from(toInstant)));
	}

	// -------------------------------------------------------------- miembros

	/**
	 * Franjas LIBRES y futuras de un instructor (por su alias), solo en las
	 * sedes donde sigue aprobado. branchId opcional para filtrar una sede.
	 */
	@Transactional(readOnly = true)
	public InstructorAvailability availability(UUID viewerId, String alias, UUID branchId) {
		viewerGuard.requireViewer(viewerId);
		UUID instructorId = profileService.findByAlias(alias).map(p -> p.userId())
				.orElseThrow(InstructorSlotService::instructorNotFound);
		List<Map<String, Object>> profile = jdbc.queryForList(
				"SELECT instructor_type, display_name FROM instructor_profiles WHERE user_id = ?", instructorId);
		Boolean approvedSomewhere = jdbc.queryForObject("""
				SELECT EXISTS (SELECT 1 FROM instructor_authorizations
				               WHERE instructor_user_id = ? AND status = 'APPROVED')""", Boolean.class, instructorId);
		if (profile.isEmpty() || !Boolean.TRUE.equals(approvedSomewhere)) {
			throw instructorNotFound();
		}
		Instant now = clock.instant();
		List<SlotView> slots = enrich(jdbc.query(SELECT_SLOT + """
				 WHERE instructor_user_id = ? AND status = 'OPEN' AND starts_at > ? AND starts_at < ?
				   AND (?::uuid IS NULL OR branch_id = ?::uuid)
				   AND EXISTS (SELECT 1 FROM instructor_authorizations a
				               WHERE a.instructor_user_id = instructor_slots.instructor_user_id
				                 AND a.branch_id = instructor_slots.branch_id AND a.status = 'APPROVED')
				ORDER BY starts_at""", ROW, instructorId, Timestamp.from(now),
				Timestamp.from(now.plus(Duration.ofDays(properties.slotsAheadDays() + 1L))), branchId, branchId))
				.stream().filter(s -> s.branchName() != null).toList();
		String type = (String) profile.get(0).get("instructor_type");
		String display = profile.get(0).get("display_name") == null ? alias.strip().toLowerCase(Locale.ROOT)
				: (String) profile.get(0).get("display_name");
		return new InstructorAvailability(alias.strip().toLowerCase(Locale.ROOT), display, type,
				"EXTERNAL".equals(type) ? "Instructor externo" : "Instructor del gimnasio",
				ratingService.summaryOf(instructorId), PAYMENT_NOTICE, slots.stream().map(SlotView::toPublic).toList());
	}

	// ---------------------------------------------------------------- ayudas

	/** Instructor con permiso en la sede Y autorizacion vigente alli; si no, 403. */
	public void requireInstructorAt(UUID instructorId, UUID branchId) {
		if (!authorizationQueryService.hasPermission(instructorId, Permissions.INSTRUCTOR_AVAILABILITY_MANAGE, branchId)
				|| !instructorQueryService.isApprovedAt(instructorId, branchId)) {
			throw new ForbiddenException("FORBIDDEN", "Acceso denegado",
					"Solo publicas franjas en las sedes donde eres instructor aprobado.");
		}
	}

	private List<SlotView> enrich(List<SlotView> rows) {
		ZoneId zone = gymSettingsQueryService.gymZone();
		Map<UUID, String> branches = branchQueryService
				.summariesOf(rows.stream().map(SlotView::branchId).distinct().toList()).stream()
				.filter(BranchSummary::active).collect(Collectors.toMap(BranchSummary::id, BranchSummary::name));
		return rows.stream().map(r -> r.localized(branches.get(r.branchId()), zone)).toList();
	}

	private static final RowMapper<SlotView> ROW = (rs, i) -> new SlotView(rs.getObject("id", UUID.class),
			rs.getObject("branch_id", UUID.class), null, null, null, 0, rs.getTimestamp("starts_at").toInstant(),
			rs.getTimestamp("ends_at").toInstant(), rs.getLong("price_cop"), rs.getString("notes"),
			rs.getString("status"), rs.getString("cancellation_reason"));

	static ResourceNotFoundException slotNotFound() {
		return new ResourceNotFoundException("SLOT_NOT_FOUND", "Franja no encontrada",
				"No existe una franja tuya con ese identificador.");
	}

	private static ResourceNotFoundException instructorNotFound() {
		return new ResourceNotFoundException("INSTRUCTOR_NOT_FOUND", "Instructor no encontrado",
				"No hay un instructor aprobado con ese alias.");
	}

	/** Fecha y hora locales del gimnasio. */
	public record NewSlot(UUID branchId, LocalDate date, LocalTime startTime, int durationMinutes, long priceCop,
			String notes) {
	}

	/** Lo que ve el instructor de sus franjas. date y startTime: hora local del gimnasio. */
	public record SlotView(UUID id, UUID branchId, String branchName, LocalDate date,
			@JsonFormat(pattern = "HH:mm") LocalTime startTime, int durationMinutes, Instant startsAt, Instant endsAt,
			long priceCop, String notes, String status, String cancellationReason) {

		SlotView localized(String branch, ZoneId zone) {
			return new SlotView(id, branchId, branch, LocalDate.ofInstant(startsAt, zone),
					LocalTime.ofInstant(startsAt, zone), (int) Duration.between(startsAt, endsAt).toMinutes(), startsAt,
					endsAt, priceCop, notes, status, cancellationReason);
		}

		PublicSlot toPublic() {
			return new PublicSlot(id, branchId, branchName, date, startTime, durationMinutes, startsAt, priceCop, notes);
		}

	}

	/** Lo que ve un miembro de una franja libre. */
	public record PublicSlot(UUID id, UUID branchId, String branchName, LocalDate date,
			@JsonFormat(pattern = "HH:mm") LocalTime startTime, int durationMinutes, Instant startsAt, long priceCop,
			String notes) {
	}

	/** rating: promedio de mancuernas, nulo hasta tener al menos 3 calificaciones. */
	public record InstructorAvailability(String alias, String displayName, String instructorType, String typeLabel,
			RatingSummary rating, String paymentNotice, List<PublicSlot> slots) {
	}

}
