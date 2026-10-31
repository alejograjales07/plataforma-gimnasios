package co.gymplatform.memberships.domain;

/** Tipo de plan (columna membership_plans.plan_type). */
public enum PlanType {
	/** Acceso ilimitado durante un periodo (Mensual, Plan Ultra). */
	TIME_BASED,
	/** Paquete de entradas con vigencia (Ticketera). */
	VISIT_PACK
}
