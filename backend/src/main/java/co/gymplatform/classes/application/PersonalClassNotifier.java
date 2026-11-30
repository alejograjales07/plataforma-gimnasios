package co.gymplatform.classes.application;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.identity.application.AccountQueryService;
import co.gymplatform.notifications.application.Notice;
import co.gymplatform.notifications.application.Notifier;
import co.gymplatform.notifications.domain.NotificationCategory;

/**
 * Avisos de clases personalizadas y de la autorizacion de instructores
 * (Diseno 09, seccion 3). Siempre dentro de la transaccion de quien cambia
 * la reserva: si el cambio se deshace, el aviso tambien.
 *
 * Al miembro se le nombra al instructor por su nombre visible (o alias);
 * al instructor, el miembro por su alias. Nunca nombres completos,
 * documentos ni telefonos, y nunca por que el gimnasio cancelo la
 * membresia de un miembro.
 */
@Component
public class PersonalClassNotifier {

	private final JdbcTemplate jdbc;
	private final Notifier notifier;
	private final AccountQueryService accountQueryService;
	private final GymSettingsQueryService gymSettingsQueryService;

	public PersonalClassNotifier(JdbcTemplate jdbc, Notifier notifier, AccountQueryService accountQueryService,
			GymSettingsQueryService gymSettingsQueryService) {
		this.jdbc = jdbc;
		this.notifier = notifier;
		this.accountQueryService = accountQueryService;
		this.gymSettingsQueryService = gymSettingsQueryService;
	}

	// ------------------------------------------------------------ reservas

	/** El miembro pidio una franja: avisa al instructor. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void requested(UUID bookingId) {
		Booking b = load(bookingId);
		toInstructor(b, "PERSONAL_BOOKING_REQUESTED", "Nueva solicitud de clase personalizada",
				b.memberAlias() + " quiere tomar tu franja del " + b.when() + " en " + b.branchName()
						+ ". Confírmala o recházala antes de la hora de la clase.");
	}

	/** El instructor confirmo: avisa al miembro. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void confirmed(UUID bookingId) {
		Booking b = load(bookingId);
		toMember(b, NotificationCategory.CLASS_CHANGES, "PERSONAL_BOOKING_CONFIRMED",
				"Tu clase personalizada fue confirmada", b.instructorName() + " confirmó tu clase del " + b.when()
						+ " en " + b.branchName() + ". El pago se acuerda directamente con el instructor.");
	}

	/** El miembro cancelo: avisa al instructor. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void cancelledByMember(UUID bookingId) {
		Booking b = load(bookingId);
		toInstructor(b, "PERSONAL_BOOKING_CANCELLED", b.memberAlias() + " canceló su clase personalizada",
				"La clase del " + b.when() + " en " + b.branchName() + " quedó cancelada.");
	}

	/** El instructor rechazo una solicitud o cancelo una clase confirmada: avisa al miembro. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void cancelledByInstructor(UUID bookingId, boolean wasRequest, String reason) {
		Booking b = load(bookingId);
		String title = wasRequest ? "Tu solicitud de clase personalizada no fue aceptada"
				: "Tu clase personalizada fue cancelada";
		toMember(b, NotificationCategory.CLASS_CHANGES, "PERSONAL_BOOKING_CANCELLED", title,
				b.instructorName() + " canceló la clase del " + b.when() + " en " + b.branchName() + ". Motivo: "
						+ reason);
	}

	/** Nadie confirmo la solicitud antes de la hora: avisa al miembro. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void expired(UUID bookingId) {
		Booking b = load(bookingId);
		toMember(b, NotificationCategory.CLASS_CHANGES, "PERSONAL_BOOKING_EXPIRED",
				"Tu solicitud de clase personalizada no fue confirmada",
				b.instructorName() + " no confirmó a tiempo tu solicitud del " + b.when()
						+ ". No tienes que hacer nada; puedes buscar otra franja.");
	}

	/**
	 * El gimnasio cancelo la reserva (sede cerrada, instructor retirado o
	 * membresia que ya no la cubre). memberReason nulo = al miembro ya se le
	 * aviso de otra forma.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void cancelledByGym(UUID bookingId, String memberReason, boolean notifyInstructor) {
		Booking b = load(bookingId);
		if (memberReason != null) {
			toMember(b, NotificationCategory.CLASS_CHANGES, "PERSONAL_BOOKING_CANCELLED",
					"Tu clase personalizada fue cancelada", "Tu clase con " + b.instructorName() + " del " + b.when()
							+ " en " + b.branchName() + " fue cancelada por el gimnasio. Motivo: " + memberReason);
		}
		if (notifyInstructor) {
			toInstructor(b, "PERSONAL_BOOKING_CANCELLED", "Se canceló una clase personalizada",
					"La clase con " + b.memberAlias() + " del " + b.when() + " en " + b.branchName()
							+ " fue cancelada por el gimnasio.");
		}
	}

	/** La clase se realizo: invita al miembro a calificarla (una sola vez). */
	@Transactional(propagation = Propagation.MANDATORY)
	public void completed(UUID bookingId, int ratingWindowDays) {
		Booking b = load(bookingId);
		notifier.notify(Notice.of(b.memberId(), NotificationCategory.CLASS_CHANGES, "PERSONAL_BOOKING_RATE",
				"¿Cómo te fue con " + b.instructorName() + "?",
				"Califica tu clase del " + b.when() + ". Tienes " + ratingWindowDays + " días para hacerlo.",
				Map.of("bookingId", bookingId)).withDedupKey("PERSONAL_RATE:" + bookingId));
	}

	/** Recordatorio antes de una clase confirmada, al miembro y al instructor. */
	@Transactional(propagation = Propagation.MANDATORY)
	public int reminder(UUID bookingId) {
		Booking b = load(bookingId);
		Map<String, Object> data = Map.of("bookingId", bookingId);
		int created = 0;
		created += notifier.notify(Notice.of(b.memberId(), NotificationCategory.CLASS_REMINDERS,
				"PERSONAL_CLASS_REMINDER", "Recordatorio: clase personalizada a las " + b.time(),
				"Tu clase con " + b.instructorName() + " es el " + b.when() + " en " + b.branchName() + ".", data)
				.withDedupKey("PERSONAL_REMINDER:" + bookingId + ":MEMBER")) ? 1 : 0;
		created += notifier.notify(Notice.of(b.instructorId(), NotificationCategory.CLASS_REMINDERS,
				"PERSONAL_CLASS_REMINDER", "Recordatorio: clase personalizada a las " + b.time(),
				"Tu clase con " + b.memberAlias() + " es el " + b.when() + " en " + b.branchName() + ".", data)
				.withDedupKey("PERSONAL_REMINDER:" + bookingId + ":INSTRUCTOR")) ? 1 : 0;
		return created;
	}

	// ---------------------------------------------------- autorizaciones

	/** Aprobado (por solicitud o dado de alta por el gimnasio). */
	@Transactional(propagation = Propagation.MANDATORY)
	public void instructorApproved(UUID instructorId, UUID authorizationId, String branchName) {
		notifier.notify(Notice.of(instructorId, NotificationCategory.INSTRUCTOR, "INSTRUCTOR_APPROVED",
				"Ya eres instructor en " + branchName,
				"Tu autorización como instructor fue aprobada. Ya puedes publicar tus horarios disponibles en "
						+ branchName + ".",
				Map.of("authorizationId", authorizationId)));
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void instructorRejected(UUID instructorId, UUID authorizationId, String branchName, String reason) {
		notifier.notify(Notice.of(instructorId, NotificationCategory.INSTRUCTOR, "INSTRUCTOR_REJECTED",
				"Tu solicitud de instructor no fue aprobada",
				"El gimnasio no aprobó tu solicitud para " + branchName + ". Motivo: " + reason,
				Map.of("authorizationId", authorizationId)));
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void instructorRevoked(UUID instructorId, UUID authorizationId, String branchName, String reason,
			int cancelledBookings) {
		String body = "El gimnasio retiró tu autorización como instructor en " + branchName + ". Motivo: " + reason;
		if (cancelledBookings > 0) {
			body += cancelledBookings == 1 ? " Se canceló 1 clase personalizada pendiente."
					: " Se cancelaron " + cancelledBookings + " clases personalizadas pendientes.";
		}
		notifier.notify(Notice.of(instructorId, NotificationCategory.INSTRUCTOR, "INSTRUCTOR_REVOKED",
				"Tu autorización como instructor fue retirada", body, Map.of("authorizationId", authorizationId)));
	}

	// ------------------------------------------------------------- ayudas

	private void toMember(Booking b, NotificationCategory category, String type, String title, String body) {
		notifier.notify(Notice.of(b.memberId(), category, type, title, body, Map.of("bookingId", b.id())));
	}

	private void toInstructor(Booking b, String type, String title, String body) {
		notifier.notify(Notice.of(b.instructorId(), NotificationCategory.INSTRUCTOR, type, title, body,
				Map.of("bookingId", b.id())));
	}

	private Booking load(UUID bookingId) {
		Map<String, Object> row = jdbc.queryForMap("""
				SELECT b.member_id, b.instructor_user_id, p.display_name, s.starts_at, br.name AS branch_name
				FROM personal_bookings b
				JOIN instructor_slots s ON s.id = b.slot_id
				JOIN instructor_profiles p ON p.user_id = b.instructor_user_id
				JOIN branches br ON br.id = s.branch_id
				WHERE b.id = ?""", bookingId);
		UUID memberId = (UUID) row.get("member_id");
		UUID instructorId = (UUID) row.get("instructor_user_id");
		Map<UUID, String> aliases = accountQueryService.aliasesOf(List.of(memberId, instructorId));
		String displayName = (String) row.get("display_name");
		return new Booking(bookingId, memberId, instructorId, aliases.getOrDefault(memberId, "Un miembro"),
				displayName != null ? displayName : aliases.getOrDefault(instructorId, "El instructor"),
				((Timestamp) row.get("starts_at")).toInstant(), (String) row.get("branch_name"),
				gymSettingsQueryService.gymZone());
	}

	private record Booking(UUID id, UUID memberId, UUID instructorId, String memberAlias, String instructorName,
			Instant startsAt, String branchName, ZoneId zone) {

		String when() {
			return ClassNotices.when(startsAt, zone);
		}

		String time() {
			return ClassNotices.time(startsAt, zone);
		}

	}

}
