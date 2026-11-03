package co.gymplatform.classes.domain;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;

/**
 * Calcula cuando ocurren las sesiones de un horario semanal. Funcion pura
 * (sin base de datos ni reloj propio) para poder probarla con cualquier fecha.
 */
public final class SessionCalendar {

	private SessionCalendar() {
	}

	/**
	 * Inicios de las sesiones que aun no empiezan, desde hoy y durante las
	 * proximas {@code weeksAhead} semanas (hoy incluido, el ultimo dia no),
	 * respetando la vigencia del horario. La hora es la local del gimnasio
	 * (la zona de {@code now}).
	 */
	public static List<ZonedDateTime> upcomingStarts(int dayOfWeek, LocalTime startTime, LocalDate validFrom,
			LocalDate validUntil, ZonedDateTime now, int weeksAhead) {
		LocalDate today = now.toLocalDate();
		LocalDate first = validFrom.isAfter(today) ? validFrom : today;
		LocalDate endExclusive = today.plusDays(7L * weeksAhead);
		if (validUntil != null && validUntil.plusDays(1).isBefore(endExclusive)) {
			endExclusive = validUntil.plusDays(1);
		}
		List<ZonedDateTime> starts = new ArrayList<>();
		for (LocalDate day = first.with(TemporalAdjusters.nextOrSame(DayOfWeek.of(dayOfWeek)));
				day.isBefore(endExclusive); day = day.plusWeeks(1)) {
			ZonedDateTime start = ZonedDateTime.of(day, startTime, now.getZone());
			if (start.isAfter(now)) {
				starts.add(start);
			}
		}
		return starts;
	}

}
