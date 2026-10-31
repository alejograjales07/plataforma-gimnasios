package co.gymplatform.memberships.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Ejemplos confirmados con el gimnasio el 2026-10-31 (prueba unitaria, sin Spring). */
class MembershipCalendarTests {

	@ParameterizedTest(name = "{0} + {1} {2} -> vence {3}")
	@CsvSource({
			// Mensualidad: se paga el 13, se entra hasta el 12, se vuelve a pagar el 13.
			"2026-10-13, MONTHS, 1, 2026-11-12",
			// Paga el 31-oct: vence el 30-nov, vuelve a pagar el 1-dic.
			"2026-10-31, MONTHS, 1, 2026-11-30",
			// Renovacion desde el 1-dic.
			"2026-12-01, MONTHS, 1, 2026-12-31",
			// Febrero sin dia 31, 30 ni 29 (2027 no es bisiesto).
			"2027-01-31, MONTHS, 1, 2027-02-28",
			"2027-01-30, MONTHS, 1, 2027-02-28",
			"2027-01-29, MONTHS, 1, 2027-02-28",
			// 2028 es bisiesto: el 29-feb existe.
			"2028-01-31, MONTHS, 1, 2028-02-29",
			"2028-01-29, MONTHS, 1, 2028-02-28",
			"2027-02-28, MONTHS, 1, 2027-03-27",
			// Varios meses de una vez.
			"2026-10-31, MONTHS, 3, 2027-01-30",
			"2026-10-15, MONTHS, 12, 2027-10-14",
			// Ticketera: 30 dias contando el de la compra.
			"2026-10-31, DAYS, 30, 2026-11-29",
			"2026-12-15, DAYS, 30, 2027-01-13",
			// Pase de un dia.
			"2026-10-31, DAYS, 1, 2026-10-31"
	})
	void calculaElUltimoDiaConAcceso(LocalDate start, DurationUnit unit, int value, LocalDate expectedEnd) {
		assertThat(MembershipCalendar.endDate(start, unit, value)).isEqualTo(expectedEnd);
	}

}
