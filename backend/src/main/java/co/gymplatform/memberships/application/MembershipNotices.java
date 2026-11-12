package co.gymplatform.memberships.application;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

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

	private static String period(Membership membership) {
		return "del " + format(membership.getStartDate()) + " al " + format(membership.getEndDate());
	}

	static String format(LocalDate date) {
		return DATE.format(date);
	}

}
