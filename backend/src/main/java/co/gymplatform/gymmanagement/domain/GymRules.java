package co.gymplatform.gymmanagement.domain;

/**
 * Reglas de funcionamiento editables por el gimnasio (Diseno 08, seccion 3;
 * columnas de gym_settings agregadas en V15). Los valores por defecto son
 * los de la migracion: se usan mientras no exista la fila de configuracion.
 */
public record GymRules(int classBookingWindowDays, int classCancelBeforeHours, int maxActiveReservations,
		int classSessionsAheadWeeks, int personalCancelBeforeHours, int instructorSlotsAheadDays,
		int ratingWindowDays, int expiringSoonDays) {

	public static final GymRules DEFAULTS = new GymRules(7, 2, 3, 2, 12, 60, 30, 7);

}
