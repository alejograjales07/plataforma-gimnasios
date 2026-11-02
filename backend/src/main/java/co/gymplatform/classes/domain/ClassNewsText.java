package co.gymplatform.classes.domain;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Texto de la noticia automatica "clase nueva" (Diseno 07, seccion 2.2).
 * Los nombres de dias y meses se escriben aqui para no depender del idioma
 * configurado en el servidor. Hora en formato de 24 horas, como el resto de la app.
 */
public final class ClassNewsText {

	private static final String[] DAYS_PLURAL = { "lunes", "martes", "miércoles", "jueves", "viernes", "sábados",
			"domingos" };
	private static final String[] MONTHS = { "enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto",
			"septiembre", "octubre", "noviembre", "diciembre" };

	private ClassNewsText() {
	}

	public static String title(String classTypeName) {
		return "Nueva clase: " + classTypeName;
	}

	/**
	 * Ejemplo: "Todos los lunes a las 19:00 en Sede Centro, con Profe Carla.
	 * Empieza el 9 de noviembre. Cupos por clase: 25. Reserva tu cupo en la
	 * sección Clases de la app."
	 */
	public static String body(int dayOfWeek, LocalTime startTime, String branchName, String instructorName,
			int capacity, LocalDate validFrom, LocalDate validUntil, LocalDate today) {
		StringBuilder text = new StringBuilder("Todos los ").append(DAYS_PLURAL[dayOfWeek - 1])
				.append(startTime.getHour() == 1 ? " a la " : " a las ")
				.append(startTime.getHour()).append(':').append(String.format("%02d", startTime.getMinute()))
				.append(" en ").append(branchName);
		if (instructorName != null) {
			text.append(", con ").append(instructorName);
		}
		text.append('.');
		if (validFrom.isAfter(today)) {
			text.append(" Empieza el ").append(date(validFrom)).append('.');
		}
		if (validUntil != null) {
			text.append(" Va hasta el ").append(date(validUntil)).append('.');
		}
		return text.append(" Cupos por clase: ").append(capacity)
				.append(". Reserva tu cupo en la sección Clases de la app.").toString();
	}

	private static String date(LocalDate date) {
		return date.getDayOfMonth() + " de " + MONTHS[date.getMonthValue() - 1];
	}

}
