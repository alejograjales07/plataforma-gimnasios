package co.gymplatform.memberships.domain;

import java.time.LocalDate;

/**
 * Calculo de vencimientos confirmado con el gimnasio (Diseno 03, seccion 5).
 * Funcion pura: no depende de la base de datos ni del reloj.
 *
 * MONTHS (mes calendario): vence el dia anterior al mismo numero de dia del
 * mes final, que es cuando se vuelve a pagar. Si ese dia no existe en el
 * mes final, vence el ultimo dia de ese mes (y se paga el dia 1 siguiente).
 *   13-oct -> 12-nov | 31-oct -> 30-nov | 31-ene -> 28-feb | 28-feb -> 27-mar
 *
 * DAYS: el dia de la compra cuenta.
 *   30 dias desde el 31-oct -> 29-nov
 */
public final class MembershipCalendar {

	private MembershipCalendar() {
	}

	/** Ultimo dia con acceso (inclusive). */
	public static LocalDate endDate(LocalDate start, DurationUnit unit, int value) {
		if (value < 1) {
			throw new IllegalArgumentException("La duracion debe ser positiva");
		}
		if (unit == DurationUnit.DAYS) {
			return start.plusDays(value - 1L);
		}
		// plusMonths ajusta al ultimo dia del mes si el dia no existe
		// (31-oct + 1 mes = 30-nov). En ese caso ese ultimo dia ES el vencimiento.
		LocalDate sameDayLater = start.plusMonths(value);
		boolean dayExists = sameDayLater.getDayOfMonth() == start.getDayOfMonth();
		return dayExists ? sameDayLater.minusDays(1) : sameDayLater;
	}

}
