package co.gymplatform.memberships.application;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import co.gymplatform.memberships.domain.Membership;
import co.gymplatform.notifications.application.Notice;
import co.gymplatform.notifications.domain.NotificationCategory;

/**
 * Textos de los avisos de membresias (Diseno 09, seccion 3). Solo el plan y
 * las fechas: nunca el precio pagado, la referencia de pago ni el motivo
 * interno de una anulacion.
 */
final class MembershipNotices {

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy",
			Locale.forLanguageTag("es-CO"));

	private MembershipNotices() {
	}

	static Notice registered(Membership membership) {
		String body = "Plan " + membership.getPlanNameSnapshot() + ": " + period(membership) + ".";
		if (membership.getVisitsIncluded() != null) {
			int left = membership.getVisitsIncluded() - membership.getVisitsUsed();
			body += " Te quedan " + left + (left == 1 ? " entrada." : " entradas.");
		}
		return Notice.of(membership.getUserId(), NotificationCategory.MEMBERSHIP, "MEMBERSHIP_REGISTERED",
				"Tu membresía quedó registrada", body, Map.of("membershipId", membership.getId()));
	}

	static Notice cancelled(Membership membership) {
		String body = "La membresía " + membership.getPlanNameSnapshot() + " (" + period(membership)
				+ ") fue anulada por el gimnasio. Si tienes dudas, acércate a recepción.";
		return Notice.of(membership.getUserId(), NotificationCategory.MEMBERSHIP, "MEMBERSHIP_CANCELLED",
				"Tu membresía fue anulada", body, Map.of("membershipId", membership.getId()));
	}

	/**
	 * Recordatorio antes de terminar. daysLeft = dias que faltan para el ultimo
	 * dia cubierto (0 = hoy es el ultimo dia).
	 */
	static Notice expiring(Reminder reminder, int daysLeft, String stage) {
		String title = switch (daysLeft) {
			case 0 -> "Tu membresía termina hoy";
			case 1 -> "Tu membresía termina mañana";
			default -> "Tu membresía termina en " + daysLeft + " días";
		};
		String body = "Tu plan " + reminder.planName() + " cubre hasta el " + format(reminder.endDate())
				+ ". Renuévalo en recepción para no perder el acceso.";
		return Notice.of(reminder.userId(), NotificationCategory.MEMBERSHIP, "MEMBERSHIP_EXPIRING", title, body,
				Map.of("membershipId", reminder.membershipId()))
				.withDedupKey("MEMBERSHIP_REMINDER:" + reminder.membershipId() + ":" + stage);
	}

	/** Aviso de membresia terminada, con los dias de gracia si aun aplican. */
	static Notice expired(Reminder reminder, LocalDate today, int graceDays) {
		String title = reminder.endDate().equals(today.minusDays(1)) ? "Tu membresía terminó ayer"
				: "Tu membresía terminó";
		String body = "Tu plan " + reminder.planName() + " cubrió hasta el " + format(reminder.endDate()) + ".";
		LocalDate graceUntil = reminder.endDate().plusDays(graceDays);
		if (graceDays > 0 && !today.isAfter(graceUntil)) {
			body += " Gracias a los días de gracia del gimnasio, puedes seguir entrando hasta el "
					+ format(graceUntil) + ".";
		}
		body += " Renuévalo en recepción cuando quieras.";
		return Notice.of(reminder.userId(), NotificationCategory.MEMBERSHIP, "MEMBERSHIP_EXPIRED", title, body,
				Map.of("membershipId", reminder.membershipId()))
				.withDedupKey("MEMBERSHIP_EXPIRED:" + reminder.membershipId());
	}

	/** Datos minimos de una membresia candidata a recordatorio. */
	record Reminder(UUID membershipId, UUID userId, String planName, LocalDate endDate) {
	}

	private static String period(Membership membership) {
		return "del " + format(membership.getStartDate()) + " al " + format(membership.getEndDate());
	}

	static String format(LocalDate date) {
		return DATE.format(date);
	}

}
