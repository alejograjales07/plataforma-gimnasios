package co.gymplatform.gymmanagement.application;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.domain.Branch;
import co.gymplatform.gymmanagement.domain.Permissions;
import co.gymplatform.gymmanagement.infrastructure.BranchRepository;
import co.gymplatform.gymmanagement.infrastructure.UserRoleRepository;
import co.gymplatform.shared.audit.AuditLogService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.error.ResourceNotFoundException;
import co.gymplatform.shared.text.PlainText;

/**
 * Administracion de sedes. Todas las operaciones exigen el permiso GLOBAL
 * "branches.manage" (solo GYM_ADMIN segun el Diseno 02) y quedan auditadas.
 *
 * Desactivar una sede (Diseno 08, seccion 4): primero se puede consultar el
 * impacto; al desactivar se exige un motivo y, en la misma transaccion, los
 * otros modulos (BranchDependents) cancelan lo futuro de la sede.
 */
@Service
public class BranchAdminService {

	static final int MAX_REASON = 500;

	private final BranchRepository branchRepository;
	private final UserRoleRepository userRoleRepository;
	private final AccessControl accessControl;
	private final AuditLogService auditLogService;
	private final ObjectProvider<BranchDependents> dependents;

	public BranchAdminService(BranchRepository branchRepository, UserRoleRepository userRoleRepository,
			AccessControl accessControl, AuditLogService auditLogService, ObjectProvider<BranchDependents> dependents) {
		this.branchRepository = branchRepository;
		this.userRoleRepository = userRoleRepository;
		this.accessControl = accessControl;
		this.auditLogService = auditLogService;
		this.dependents = dependents;
	}

	@Transactional(readOnly = true)
	public List<Branch> listAll(UUID actorId) {
		accessControl.requireGlobal(actorId, Permissions.BRANCHES_MANAGE);
		return branchRepository.findAllByOrderByNameAsc();
	}

	@Transactional
	public Branch create(UUID actorId, NewBranch data) {
		accessControl.requireGlobal(actorId, Permissions.BRANCHES_MANAGE);
		String slug = data.slug().strip().toLowerCase(Locale.ROOT);
		String name = data.name().strip();
		if (branchRepository.existsBySlug(slug)) {
			throw new ConflictException("BRANCH_SLUG_TAKEN", "Identificador en uso",
					"Ya existe una sede con ese identificador (slug).");
		}
		if (branchRepository.existsByNameIgnoreCase(name)) {
			throw new ConflictException("BRANCH_NAME_TAKEN", "Nombre en uso", "Ya existe una sede con ese nombre.");
		}
		Branch branch = branchRepository.save(new Branch(name, slug, data.address(), data.city(), data.phone()));
		auditLogService.record(actorId, "BRANCH_CREATED", "branch", branch.getId());
		return branch;
	}

	/** Lo que se cancelaria (y lo que se conserva) si se desactiva la sede. No cambia nada. */
	@Transactional(readOnly = true)
	public DeactivationImpact deactivationImpact(UUID actorId, UUID branchId) {
		accessControl.requireGlobal(actorId, Permissions.BRANCHES_MANAGE);
		Branch branch = find(branchId);
		Map<String, Integer> toCancel = new LinkedHashMap<>();
		Map<String, Integer> kept = new LinkedHashMap<>();
		kept.put("staffRoles", activeStaffRoles(branchId));
		dependents.orderedStream().forEach(d -> {
			BranchDependents.Impact impact = d.impact(branchId);
			toCancel.putAll(impact.toCancel());
			kept.putAll(impact.kept());
		});
		return new DeactivationImpact(branch, toCancel, kept);
	}

	/** Desactiva la sede con motivo y cancela todo lo futuro que depende de ella. */
	@Transactional
	public Deactivation deactivate(UUID actorId, UUID branchId, String reason) {
		accessControl.requireGlobal(actorId, Permissions.BRANCHES_MANAGE);
		Branch branch = find(branchId);
		if (!branch.isActive()) {
			throw new ConflictException("BRANCH_ALREADY_INACTIVE", "Sede inactiva", "Esa sede ya estaba desactivada.");
		}
		String cleanReason = PlainText.clean(reason);
		if (cleanReason == null) {
			throw new BusinessRuleException("REASON_REQUIRED", "Falta el motivo", "Indica el motivo para desactivar la sede.");
		}
		if (cleanReason.length() > MAX_REASON) {
			throw new BusinessRuleException("TEXT_TOO_LONG", "Motivo demasiado largo",
					"El motivo admite hasta " + MAX_REASON + " caracteres.");
		}
		branch.deactivate();
		branchRepository.saveAndFlush(branch);
		Map<String, Integer> cancelled = new LinkedHashMap<>();
		dependents.orderedStream().forEach(d -> cancelled.putAll(d.cancelForDeactivation(branchId, actorId, cleanReason)));
		Map<String, Object> after = new LinkedHashMap<>();
		after.put("status", "INACTIVE");
		after.put("reason", cleanReason);
		after.put("cancelled", cancelled);
		auditLogService.record(actorId, "BRANCH_DEACTIVATED", "branch", branchId, branchId, Map.of("status", "ACTIVE"),
				after);
		return new Deactivation(branch, cancelled);
	}

	/** Reactivar no recupera lo cancelado: el gimnasio vuelve a programar lo que necesite. */
	@Transactional
	public Branch activate(UUID actorId, UUID branchId) {
		accessControl.requireGlobal(actorId, Permissions.BRANCHES_MANAGE);
		Branch branch = find(branchId);
		branch.activate();
		auditLogService.record(actorId, "BRANCH_ACTIVATED", "branch", branch.getId());
		return branch;
	}

	private Branch find(UUID branchId) {
		return branchRepository.findById(branchId).orElseThrow(() -> new ResourceNotFoundException(
				"BRANCH_NOT_FOUND", "Sede no encontrada", "No existe una sede con ese identificador."));
	}

	private int activeStaffRoles(UUID branchId) {
		return userRoleRepository.findAllByRevokedAtIsNullAndBranchIdAndRoleCodeInOrderByGrantedAtAsc(branchId,
				StaffRoleService.STAFF_ROLES).size();
	}

	/** toCancel: lo futuro que se cancelaria; kept: lo que se conserva (roles, instructores aprobados). */
	public record DeactivationImpact(Branch branch, Map<String, Integer> toCancel, Map<String, Integer> kept) {
	}

	public record Deactivation(Branch branch, Map<String, Integer> cancelled) {
	}

	public record NewBranch(String name, String slug, String address, String city, String phone) {
	}

}
