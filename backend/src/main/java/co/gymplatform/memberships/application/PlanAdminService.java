package co.gymplatform.memberships.application;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.AccessControl;
import co.gymplatform.gymmanagement.application.BranchQueryService;
import co.gymplatform.gymmanagement.application.BranchQueryService.BranchSummary;
import co.gymplatform.gymmanagement.domain.Permissions;
import co.gymplatform.memberships.domain.BranchAccess;
import co.gymplatform.memberships.domain.DurationUnit;
import co.gymplatform.memberships.domain.MembershipPlan;
import co.gymplatform.memberships.domain.PlanTerms;
import co.gymplatform.memberships.domain.PlanType;
import co.gymplatform.memberships.infrastructure.MembershipPlanRepository;
import co.gymplatform.shared.audit.AuditLogService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.error.ResourceNotFoundException;

/**
 * Administracion de planes. Todo exige el permiso GLOBAL "plans.manage"
 * (solo GYM_ADMIN, Diseno 02) y queda auditado con valores antes/despues.
 */
@Service
public class PlanAdminService {

	static final int MAX_MONTHS = 24;
	static final int MAX_DAYS = 366;
	static final int MAX_VISITS = 1000;

	private final MembershipPlanRepository planRepository;
	private final BranchQueryService branchQueryService;
	private final AccessControl accessControl;
	private final AuditLogService auditLogService;

	public PlanAdminService(MembershipPlanRepository planRepository, BranchQueryService branchQueryService,
			AccessControl accessControl, AuditLogService auditLogService) {
		this.planRepository = planRepository;
		this.branchQueryService = branchQueryService;
		this.accessControl = accessControl;
		this.auditLogService = auditLogService;
	}

	@Transactional(readOnly = true)
	public List<PlanView> listAll(UUID actorId) {
		accessControl.requireGlobal(actorId, Permissions.PLANS_MANAGE);
		return planRepository.findAllByOrderBySortOrderAscNameAsc().stream().map(PlanView::from).toList();
	}

	@Transactional
	public PlanView create(UUID actorId, String code, PlanType planType, PlanTerms terms) {
		accessControl.requireGlobal(actorId, Permissions.PLANS_MANAGE);
		validate(planType, terms);
		if (planRepository.existsByCode(code)) {
			throw codeTaken();
		}
		if (planRepository.existsByNameIgnoreCase(terms.name().strip())) {
			throw nameTaken();
		}
		MembershipPlan plan;
		try {
			plan = planRepository.saveAndFlush(new MembershipPlan(code, planType, terms));
		}
		catch (DataIntegrityViolationException ex) {
			// Otra persona creo un plan con el mismo codigo o nombre en el mismo instante.
			throw nameTaken();
		}
		auditLogService.record(actorId, "PLAN_CREATED", "membership_plan", plan.getId(), null, null, plan.describe());
		return PlanView.from(plan);
	}

	@Transactional
	public PlanView update(UUID actorId, UUID planId, PlanTerms terms) {
		accessControl.requireGlobal(actorId, Permissions.PLANS_MANAGE);
		MembershipPlan plan = find(planId);
		validate(plan.getPlanType(), terms);
		if (planRepository.existsByNameIgnoreCaseAndIdNot(terms.name().strip(), planId)) {
			throw nameTaken();
		}
		Map<String, Object> before = plan.describe();
		plan.update(terms);
		try {
			planRepository.flush();
		}
		catch (DataIntegrityViolationException ex) {
			throw nameTaken();
		}
		auditLogService.record(actorId, "PLAN_UPDATED", "membership_plan", plan.getId(), null, before,
				plan.describe());
		return PlanView.from(plan);
	}

	@Transactional
	public PlanView changeStatus(UUID actorId, UUID planId, boolean active) {
		accessControl.requireGlobal(actorId, Permissions.PLANS_MANAGE);
		MembershipPlan plan = find(planId);
		if (active) {
			plan.activate();
		}
		else {
			plan.deactivate();
		}
		auditLogService.record(actorId, active ? "PLAN_ACTIVATED" : "PLAN_DEACTIVATED", "membership_plan",
				plan.getId());
		return PlanView.from(plan);
	}

	/** Encender o apagar la venta en linea de un plan. Auditado. */
	@Transactional
	public PlanView changeOnlineSale(UUID actorId, UUID planId, boolean enabled) {
		accessControl.requireGlobal(actorId, Permissions.PLANS_MANAGE);
		MembershipPlan plan = find(planId);
		boolean before = plan.isSoldOnline();
		plan.changeOnlineSale(enabled);
		if (before != enabled) {
			auditLogService.record(actorId, "PLAN_ONLINE_SALE_CHANGED", "membership_plan", plan.getId(), null,
					Map.of("soldOnline", before), Map.of("soldOnline", enabled));
		}
		return PlanView.from(plan);
	}

	private MembershipPlan find(UUID planId) {
		return planRepository.findById(planId).orElseThrow(() -> new ResourceNotFoundException("PLAN_NOT_FOUND",
				"Plan no encontrado", "No existe un plan con ese identificador."));
	}

	/** Reglas de forma del plan (las mismas que exige la migracion V6). */
	private void validate(PlanType planType, PlanTerms terms) {
		int max = terms.durationUnit() == DurationUnit.MONTHS ? MAX_MONTHS : MAX_DAYS;
		if (terms.durationValue() < 1 || terms.durationValue() > max) {
			throw new BusinessRuleException("INVALID_DURATION", "Duración no válida",
					terms.durationUnit() == DurationUnit.MONTHS ? "La duración debe estar entre 1 y 24 meses."
							: "La duración debe estar entre 1 y 366 días.");
		}
		if (planType == PlanType.VISIT_PACK) {
			Integer visits = terms.visitsIncluded();
			if (visits == null || visits < 1 || visits > MAX_VISITS) {
				throw new BusinessRuleException("INVALID_VISITS", "Entradas no válidas",
						"Una ticketera debe incluir entre 1 y 1000 entradas.");
			}
		}
		else if (terms.visitsIncluded() != null) {
			throw new BusinessRuleException("INVALID_VISITS", "Entradas no válidas",
					"Solo las ticketeras tienen número de entradas.");
		}
		if (terms.branchAccess() == BranchAccess.SELECTED_BRANCHES) {
			if (terms.branchIds().isEmpty()) {
				throw new BusinessRuleException("BRANCHES_REQUIRED", "Faltan las sedes",
						"Indica al menos una sede para este plan.");
			}
			Set<UUID> activeBranches = branchQueryService.summariesOf(terms.branchIds()).stream()
					.filter(BranchSummary::active).map(BranchSummary::id).collect(Collectors.toSet());
			if (!activeBranches.containsAll(terms.branchIds())) {
				throw new BusinessRuleException("INVALID_BRANCHES", "Sedes no válidas",
						"Todas las sedes del plan deben existir y estar activas.");
			}
		}
		else if (!terms.branchIds().isEmpty()) {
			throw new BusinessRuleException("BRANCHES_NOT_ALLOWED", "Sedes no aplican",
					"Solo los planes con sedes seleccionadas llevan lista de sedes.");
		}
	}

	private static ConflictException codeTaken() {
		return new ConflictException("PLAN_CODE_TAKEN", "Código en uso", "Ya existe un plan con ese código.");
	}

	private static ConflictException nameTaken() {
		return new ConflictException("PLAN_NAME_TAKEN", "Nombre en uso", "Ya existe un plan con ese nombre.");
	}

}
