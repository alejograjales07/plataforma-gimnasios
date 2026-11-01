package co.gymplatform.memberships.domain;

/**
 * Situacion actual de un cliente, CALCULADA por el servidor con la fecha
 * del gimnasio (Diseno 03, seccion 4). No se guarda ni se edita a mano.
 * Prioridad en el orden en que aparecen.
 */
public enum EffectiveStatus {
	/** La cuenta no esta vinculada (o la vinculacion fue rechazada). */
	PENDING_VERIFICATION,
	/** Tiene una membresia vigente hoy. */
	ACTIVE,
	/** No tiene membresia vigente, pero si una que empieza mas adelante. */
	SCHEDULED,
	/** Tuvo membresias y todas terminaron. */
	EXPIRED,
	/** Vinculada, pero nunca ha tenido membresia. */
	NONE
}
