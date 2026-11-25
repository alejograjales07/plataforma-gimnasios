package co.gymplatform.classes.application;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import co.gymplatform.notifications.application.Notice;
import co.gymplatform.notifications.domain.NotificationCategory;

/**
 * Textos de los avisos de clases (Diseno 09, seccion 3). Fechas en la zona
 * del gimnasio. Solo nombres publicos: la clase, la sede y el alias o el
 * nombre visible del instructor; nunca datos privados.
 */
final class ClassNotices {

	private static final Locale SPANISH = Locale.forLanguageTag("es-CO");
	private static final DateTimeFormatter DAY_AND_TIME = DateTimeFormatter
			.ofPattern("EEEE d 'de' MMMM 'a las' HH:mm", SPANISH);
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", SPANISH);

	private ClassNotices() {
	}

	/** Datos de una sesion grupal para los textos. */
	record SessionInfo(UUID sessionId, String className, String branchName, Instant startsAt) {
	}

	/** El gimnasio cancelo la clase (una sesion, un horario completo o la sede). */
	static Notice sessionCancelled(UUID userId, UUID reservationId, SessionInfo session, String reason, ZoneId zone) {
		String body = "La clase del " + when(session.startsAt(), zone) + " en " + session.branchName()
				+ " fue cancelada. Motivo: " + reason;
		return Notice.of(userId, NotificationCategory.CLASS_CHANGES, "CLASS_SESSION_CANCELLED",
				"Se canceló tu clase de " + session.className(), body,
				Map.of("reservationId", reservationId, "sessionId", session.sessionId()));
	}

	/** Reservas canceladas porque la membresia que las cubria fue anulada. */
	static Notice bookingsCancelledByMembership(UUID userId, int count) {
		String body = count == 1
				? "Como tu membresía fue anulada, se canceló 1 reserva de clase que ya no quedaba cubierta."
				: "Como tu membresía fue anulada, se cancelaron " + count
						+ " reservas de clases que ya no quedaban cubiertas.";
		return Notice.of(userId, NotificationCategory.CLASS_CHANGES, "CLASS_BOOKINGS_CANCELLED",
				"Se cancelaron tus reservas de clases", body + " Puedes revisarlas en tus reservas.", Map.of());
	}

	/** Recordatorio antes de una clase grupal reservada. Uno por reserva. */
	static Notice groupClassReminder(UUID userId, UUID reservationId, SessionInfo session, ZoneId zone) {
		String body = "Tu clase de " + session.className() + " es el " + when(session.startsAt(), zone) + " en "
				+ session.branchName() + ". Si no puedes ir, cancela tu reserva para liberar el cupo.";
		return Notice.of(userId, NotificationCategory.CLASS_REMINDERS, "CLASS_REMINDER",
				"Recordatorio: " + session.className() + " a las " + TIME.format(session.startsAt().atZone(zone)),
				body, Map.of("reservationId", reservationId, "sessionId", session.sessionId()))
				.withDedupKey("CLASS_REMINDER:" + reservationId);
	}

	/** Por ejemplo: "19:00". */
	static String time(Instant instant, ZoneId zone) {
		return TIME.format(instant.atZone(zone));
	}

	/** Por ejemplo: "martes 17 de noviembre a las 19:00". */
	static String when(Instant instant, ZoneId zone) {
		return DAY_AND_TIME.format(instant.atZone(zone));
	}

}
