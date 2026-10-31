package co.gymplatform.memberships.domain;

import java.util.Set;
import java.util.UUID;

/**
 * Condiciones editables de un plan. El codigo y el tipo de plan no estan
 * aqui porque no cambian despues de crearlo.
 */
public record PlanTerms(String name, String description, DurationUnit durationUnit, int durationValue,
		Integer visitsIncluded, BranchAccess branchAccess, Set<UUID> branchIds, boolean includesGroupClasses,
		long priceCop, int sortOrder) {

	public PlanTerms {
		branchIds = branchIds == null ? Set.of() : Set.copyOf(branchIds);
	}

}
