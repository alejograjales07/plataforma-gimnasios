package co.gymplatform.memberships.application;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.BranchQueryService;
import co.gymplatform.gymmanagement.application.BranchQueryService.BranchSummary;
import co.gymplatform.memberships.domain.BranchAccess;
import co.gymplatform.memberships.domain.DurationUnit;
import co.gymplatform.memberships.domain.MembershipPlan;
import co.gymplatform.memberships.domain.PlanType;
import co.gymplatform.memberships.infrastructure.MembershipPlanRepository;

/**
 * Catalogo publico de planes: solo los activos, ordenados como los define
 * el gimnasio. Es la misma informacion que el gimnasio publica en redes.
 */
@Service
public class PlanCatalogService {

	private final MembershipPlanRepository planRepository;
	private final BranchQueryService branchQueryService;

	public PlanCatalogService(MembershipPlanRepository planRepository, BranchQueryService branchQueryService) {
		this.planRepository = planRepository;
		this.branchQueryService = branchQueryService;
	}

	@Transactional(readOnly = true)
	public List<PublicPlan> listActivePlans() {
		return planRepository.findAllByActiveTrueOrderBySortOrderAscNameAsc().stream().map(this::toPublic).toList();
	}

	private PublicPlan toPublic(MembershipPlan plan) {
		List<PublicBranch> branches = plan.getBranchAccess() != BranchAccess.SELECTED_BRANCHES ? List.of()
				: branchQueryService.summariesOf(plan.getBranchIds()).stream().filter(BranchSummary::active)
						.map(b -> new PublicBranch(b.name(), b.slug())).toList();
		return new PublicPlan(plan.getId(), plan.getCode(), plan.getName(), plan.getDescription(), plan.getPlanType(),
				plan.getDurationUnit(), plan.getDurationValue(), plan.getVisitsIncluded(), plan.getBranchAccess(),
				branches, plan.isIncludesGroupClasses(), plan.getPriceCop(), plan.isSoldOnline());
	}

	/**
	 * branches solo se llena con SELECTED_BRANCHES (y solo con sedes activas).
	 * soldOnline: se puede comprar desde la app.
	 */
	public record PublicPlan(UUID id, String code, String name, String description, PlanType planType,
			DurationUnit durationUnit, int durationValue, Integer visitsIncluded, BranchAccess branchAccess,
			List<PublicBranch> branches, boolean includesGroupClasses, long priceCop, boolean soldOnline) {
	}

	public record PublicBranch(String name, String slug) {
	}

}
