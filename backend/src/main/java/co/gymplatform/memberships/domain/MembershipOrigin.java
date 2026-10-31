package co.gymplatform.memberships.domain;

/** De donde viene una membresia (columna memberships.origin). */
public enum MembershipOrigin {
	/** Pagada en recepcion. */
	RECEPTION,
	/** Pago en linea (etapa de pagos). */
	ONLINE_PAYMENT,
	/** Carga masiva desde el sistema del gimnasio (futuro). */
	IMPORT
}
