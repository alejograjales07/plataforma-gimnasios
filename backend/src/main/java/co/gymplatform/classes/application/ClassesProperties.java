package co.gymplatform.classes.application;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Reglas configurables de clases por instalacion (prefijo "gym.classes",
 * Diseno 07 seccion 5). Si falta un valor se usa el aprobado para Imperial.
 */
@ConfigurationProperties(prefix = "gym.classes")
public record ClassesProperties(Integer bookingWindowDays, Integer cancelBeforeHours, Integer maxActiveReservations,
		Integer sessionsAheadWeeks, Integer personalCancelBeforeHours, Integer slotsAheadDays,
		Integer ratingWindowDays) {

	public ClassesProperties {
		bookingWindowDays = bookingWindowDays == null ? 7 : bookingWindowDays;
		cancelBeforeHours = cancelBeforeHours == null ? 2 : cancelBeforeHours;
		maxActiveReservations = maxActiveReservations == null ? 3 : maxActiveReservations;
		sessionsAheadWeeks = sessionsAheadWeeks == null ? 2 : sessionsAheadWeeks;
		personalCancelBeforeHours = personalCancelBeforeHours == null ? 12 : personalCancelBeforeHours;
		slotsAheadDays = slotsAheadDays == null ? 60 : slotsAheadDays;
		ratingWindowDays = ratingWindowDays == null ? 30 : ratingWindowDays;
	}

}
