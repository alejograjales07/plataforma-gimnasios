package co.gymplatform.memberships.domain;

/** Sedes a las que da acceso un plan. */
public enum BranchAccess {
	/** Una sede: la del cliente, elegida al comprar. */
	HOME_BRANCH,
	/** Todas las sedes del gimnasio. */
	ALL_BRANCHES,
	/** Solo las sedes listadas en membership_plan_branches. */
	SELECTED_BRANCHES
}
