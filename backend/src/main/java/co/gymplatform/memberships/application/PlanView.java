package co.gymplatform.memberships.application;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import co.gymplatform.memberships.domain.BranchAccess;
import co.gymplatform.memberships.domain.DurationUnit;
import co.gymplatform.memberships.domain.MembershipPlan;
import co.gymplatform.memberships.domain.PlanType;

/** Vista administrativa de un plan (incluye estado y fechas). */
public record PlanView(UUID id, String code, String name, String description, PlanType planType,
		DurationUnit durationUnit, int durationValue, Integer visitsIncluded, BranchAccess branchAccess,
		Set<UUID> branchIds, boolean includesGroupClasses, long priceCop, int sortOrder, boolean active,
		boolean soldOnline, Instant createdAt, Instant updatedAt) {

	static PlanView from(MembershipPlan plan) {
		return new PlanView(plan.getId(), plan.getCode(), plan.getName(), plan.getDescription(), plan.getPlanType(),
				plan.getDurationUnit(), plan.getDurationValue(), plan.getVisitsIncluded(), plan.getBranchAccess(),
				plan.getBranchIds(), plan.isIncludesGroupClasses(), plan.getPriceCop(), plan.getSortOrder(),
				plan.isActive(), plan.isSoldOnline(), plan.getCreatedAt(), plan.getUpdatedAt());
	}

}
