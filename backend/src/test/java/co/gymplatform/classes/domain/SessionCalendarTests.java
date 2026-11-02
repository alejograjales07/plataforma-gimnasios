package co.gymplatform.classes.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Fechas de las sesiones y texto de la noticia (sin base de datos). */
class SessionCalendarTests {

	private static final ZoneId BOGOTA = ZoneId.of("America/Bogota");
	private static final LocalTime SIETE_PM = LocalTime.of(19, 0);

	/** Lunes 2 de noviembre de 2026 a la hora indicada. */
	private static ZonedDateTime lunes(int hora, int minuto) {
		return ZonedDateTime.of(LocalDate.of(2026, 11, 2), LocalTime.of(hora, minuto), BOGOTA);
	}

	private static List<String> starts(int day, LocalDate from, LocalDate until, ZonedDateTime now) {
		return SessionCalendar.upcomingStarts(day, SIETE_PM, from, until, now, 2).stream()
				.map(z -> z.toOffsetDateTime().toString()).toList();
	}

	@Test
	void generaLasDosSemanasSiguientesConLaHoraDeBogota() {
		assertThat(starts(1, LocalDate.of(2026, 11, 1), null, lunes(10, 0)))
				.containsExactly("2026-11-02T19:00-05:00", "2026-11-09T19:00-05:00");
		assertThat(starts(3, LocalDate.of(2026, 11, 1), null, lunes(10, 0)))
				.containsExactly("2026-11-04T19:00-05:00", "2026-11-11T19:00-05:00");
	}

	@Test
	void unaClaseQueYaEmpezoHoyNoSeGenera() {
		assertThat(starts(1, LocalDate.of(2026, 11, 1), null, lunes(19, 0))).containsExactly("2026-11-09T19:00-05:00");
	}

	@Test
	void respetaLaVigenciaDelHorario() {
		// Empieza en el futuro.
		assertThat(starts(3, LocalDate.of(2026, 11, 10), null, lunes(10, 0))).containsExactly("2026-11-11T19:00-05:00");
		// Termina antes del fin de la ventana (el ultimo dia vigente cuenta).
		assertThat(starts(1, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 2), lunes(10, 0)))
				.containsExactly("2026-11-02T19:00-05:00");
		// Empieza despues de la ventana de 2 semanas: nada todavia.
		assertThat(starts(1, LocalDate.of(2026, 11, 20), null, lunes(10, 0))).isEmpty();
	}

	@Test
	void laNoticiaDiceDiaHoraSedeEInstructor() {
		LocalDate hoy = LocalDate.of(2026, 11, 2);
		assertThat(ClassNewsText.title("Rumbaterapia")).isEqualTo("Nueva clase: Rumbaterapia");
		assertThat(ClassNewsText.body(1, SIETE_PM, "Sede Centro", "Profe Carla", 25, LocalDate.of(2026, 11, 9), null,
				hoy)).isEqualTo("Todos los lunes a las 19:00 en Sede Centro, con Profe Carla. Empieza el 9 de noviembre."
						+ " Cupos por clase: 25. Reserva tu cupo en la sección Clases de la app.");
		assertThat(ClassNewsText.body(6, LocalTime.of(8, 5), "Sede Sur", null, 10, hoy, LocalDate.of(2026, 12, 19), hoy))
				.isEqualTo("Todos los sábados a las 8:05 en Sede Sur. Va hasta el 19 de diciembre."
						+ " Cupos por clase: 10. Reserva tu cupo en la sección Clases de la app.");
	}

}
