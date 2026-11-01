package co.gymplatform.memberships.domain;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

/**
 * Calcula el estado efectivo. Funcion pura: recibe "hoy" ya convertido a la
 * zona horaria del gimnasio, asi se prueba sin base de datos ni reloj real.
 *
 * Una membresia esta vigente si no esta anulada, start <= hoy <= end + gracia
 * y, si es ticketera, aun le quedan entradas.
 */
public final class MembershipStatusCalculator {

	private MembershipStatusCalculator() {
	}

	public static Evaluation evaluate(boolean verified, List<Membership> memberships, LocalDate today,
			int graceDays) {
		if (!verified) {
			return new Evaluation(EffectiveStatus.PENDING_VERIFICATION, null, null, null);
		}
		List<Membership> valid = memberships.stream().filter(m -> !m.isCancelled())
				.sorted(Comparator.comparing(Membership::getStartDate)).toList();
		if (valid.isEmpty()) {
			return new Evaluation(EffectiveStatus.NONE, null, null, null);
		}
		// Primero la que cubre hoy sin gracia; si ninguna, la que esta en gracia.
		Membership current = valid.stream().filter(m -> covers(m, today, 0)).findFirst()
				.orElseGet(() -> valid.stream().filter(m -> covers(m, today, graceDays)).findFirst().orElse(null));
		Membership next = valid.stream().filter(m -> m.getStartDate().isAfter(today)).findFirst().orElse(null);
		LocalDate paidThrough = valid.stream().filter(m -> hasVisitsLeft(m)).map(Membership::getEndDate)
				.filter(end -> !end.isBefore(today)).max(Comparator.naturalOrder()).orElse(null);
		EffectiveStatus status = current != null ? EffectiveStatus.ACTIVE
				: next != null ? EffectiveStatus.SCHEDULED : EffectiveStatus.EXPIRED;
		return new Evaluation(status, current, next, paidThrough);
	}

	private static boolean covers(Membership m, LocalDate today, int graceDays) {
		return !m.getStartDate().isAfter(today) && !today.isAfter(m.getEndDate().plusDays(graceDays))
				&& hasVisitsLeft(m);
	}

	private static boolean hasVisitsLeft(Membership m) {
		return m.getVisitsIncluded() == null || m.getVisitsUsed() < m.getVisitsIncluded();
	}

	/**
	 * current: la membresia vigente hoy (o null). next: la proxima que empieza
	 * despues de hoy (o null). paidThrough: ultimo dia ya pagado (o null).
	 */
	public record Evaluation(EffectiveStatus status, Membership current, Membership next, LocalDate paidThrough) {

		public boolean isActive() {
			return status == EffectiveStatus.ACTIVE;
		}

	}

}
