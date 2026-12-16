package co.gymplatform.gymmanagement.domain;

/**
 * Reglas de funcionamiento editables por el gimnasio (Diseno 08, seccion 3,
 * columnas de V15; Diseno 09, seccion 6, columnas de V17). Los valores por
 * defecto son los de las migraciones: se usan mientras no exista la fila de
 * configuracion.
 *
 * membershipReminderSecondDays = 0 apaga el segundo aviso de vencimiento y
 * classReminderHours = 0 apaga el recordatorio de clase.
 *
 * communityRequiresActiveMembership (V18, Diseno 10, seccion 9): apagado,
 * la comunidad esta abierta a todo miembro vinculado aunque este vencido.
 */
public record GymRules(int classBookingWindowDays, int classCancelBeforeHours, int maxActiveReservations,
		int classSessionsAheadWeeks, int personalCancelBeforeHours, int instructorSlotsAheadDays,
		int ratingWindowDays, int expiringSoonDays, int membershipReminderFirstDays,
		int membershipReminderSecondDays, int classReminderHours, int notificationRetentionDays,
		boolean communityRequiresActiveMembership) {

	public static final GymRules DEFAULTS = new GymRules(7, 2, 3, 2, 12, 60, 30, 7, 3, 1, 2, 90, false);

}
