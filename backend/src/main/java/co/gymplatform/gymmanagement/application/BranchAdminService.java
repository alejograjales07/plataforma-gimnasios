package co.gymplatform.gymmanagement.application;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.domain.Branch;
import co.gymplatform.gymmanagement.domain.Permissions;
import co.gymplatform.gymmanagement.infrastructure.BranchRepository;
import co.gymplatform.shared.audit.AuditLogService;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.error.ResourceNotFoundException;

/**
 * Administracion de sedes. Todas las operaciones exigen el permiso GLOBAL
 * "branches.manage" (solo GYM_ADMIN segun el Diseno 02) y quedan auditadas.
 */
@Service
public class BranchAdminService {

	private final BranchRepository branchRepository;
	private final AccessControl accessControl;
	private final AuditLogService auditLogService;

	public BranchAdminService(BranchRepository branchRepository, AccessControl accessControl,
			AuditLogService auditLogService) {
		this.branchRepository = branchRepository;
		this.accessControl = accessControl;
		this.auditLogService = auditLogService;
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

	@Transactional
	public Branch changeStatus(UUID actorId, UUID branchId, boolean active) {
		accessControl.requireGlobal(actorId, Permissions.BRANCHES_MANAGE);
		Branch branch = branchRepository.findById(branchId).orElseThrow(() -> new ResourceNotFoundException(
				"BRANCH_NOT_FOUND", "Sede no encontrada", "No existe una sede con ese identificador."));
		if (active) {
			branch.activate();
		}
		else {
			branch.deactivate();
		}
		auditLogService.record(actorId, active ? "BRANCH_ACTIVATED" : "BRANCH_DEACTIVATED", "branch", branch.getId());
		return branch;
	}

	public record NewBranch(String name, String slug, String address, String city, String phone) {
	}

}
