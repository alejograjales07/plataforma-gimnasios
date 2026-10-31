package co.gymplatform.gymmanagement.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.domain.Branch;
import co.gymplatform.gymmanagement.domain.BranchStatus;
import co.gymplatform.gymmanagement.domain.Permissions;
import co.gymplatform.gymmanagement.domain.UserRole;
import co.gymplatform.gymmanagement.infrastructure.BranchRepository;
import co.gymplatform.gymmanagement.infrastructure.UserRoleRepository;
import co.gymplatform.identity.application.AccountQueryService;
import co.gymplatform.identity.application.AccountQueryService.AccountSummary;
import co.gymplatform.shared.audit.AuditLogService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.error.ResourceNotFoundException;

/**
 * Asignacion y revocacion de roles de personal (Diseno 02, seccion 4).
 *
 * Quien puede hacer que:
 * - GYM_ADMIN (permiso staff.roles.assign GLOBAL): asigna y revoca
 *   RECEPTIONIST y BRANCH_ADMIN en cualquier sede, y MODERATOR y GYM_ADMIN.
 * - BRANCH_ADMIN (staff.roles.assign en SU sede): solo RECEPTIONIST de su sede.
 * - Nadie cambia sus propios roles.
 * - Nunca puede quedar el gimnasio sin un GYM_ADMIN vigente.
 *
 * MEMBER lo asigna el sistema al registrarse, e INSTRUCTOR llega con la
 * autorizacion de instructores (etapa de clases): ninguno se asigna aqui.
 */
@Service
public class StaffRoleService {

	/** Roles que exigen sede. */
	static final Set<String> BRANCH_ROLES = Set.of(UserRole.RECEPTIONIST, UserRole.BRANCH_ADMIN);

	/** Roles globales que se asignan aqui. */
	static final Set<String> GLOBAL_ROLES = Set.of(UserRole.MODERATOR, UserRole.GYM_ADMIN);

	/** Roles que se muestran en el listado del personal. */
	static final Set<String> STAFF_ROLES = Set.of(UserRole.RECEPTIONIST, UserRole.BRANCH_ADMIN,
			UserRole.MODERATOR, UserRole.GYM_ADMIN, UserRole.INSTRUCTOR);

	private final UserRoleRepository userRoleRepository;
	private final BranchRepository branchRepository;
	private final AccountQueryService accountQueryService;
	private final AuthorizationQueryService authorizationQueryService;
	private final AccessControl accessControl;
	private final AuditLogService auditLogService;
	private final Clock clock;

	public StaffRoleService(UserRoleRepository userRoleRepository, BranchRepository branchRepository,
			AccountQueryService accountQueryService, AuthorizationQueryService authorizationQueryService,
			AccessControl accessControl, AuditLogService auditLogService, Clock clock) {
		this.userRoleRepository = userRoleRepository;
		this.branchRepository = branchRepository;
		this.accountQueryService = accountQueryService;
		this.authorizationQueryService = authorizationQueryService;
		this.accessControl = accessControl;
		this.auditLogService = auditLogService;
		this.clock = clock;
	}

	/**
	 * Personal vigente. Sin sede: todo el gimnasio (solo GYM_ADMIN).
	 * Con sede: el personal de esa sede (tambien BRANCH_ADMIN de esa sede).
	 */
	@Transactional(readOnly = true)
	public List<StaffAssignment> list(UUID actorId, UUID branchId) {
		List<UserRole> assignments;
		if (branchId == null) {
			accessControl.requireGlobal(actorId, Permissions.STAFF_ROLES_ASSIGN);
			assignments = userRoleRepository.findAllByRevokedAtIsNullAndRoleCodeInOrderByGrantedAtAsc(STAFF_ROLES);
		}
		else {
			accessControl.requireInBranch(actorId, Permissions.STAFF_ROLES_ASSIGN, branchId);
			assignments = userRoleRepository.findAllByRevokedAtIsNullAndBranchIdAndRoleCodeInOrderByGrantedAtAsc(
					branchId, STAFF_ROLES);
		}
		Map<UUID, String> aliases = accountQueryService
				.aliasesOf(assignments.stream().map(UserRole::getUserId).distinct().toList());
		return assignments.stream().map(a -> StaffAssignment.of(a, aliases.get(a.getUserId()))).toList();
	}

	@Transactional
	public StaffAssignment grant(UUID actorId, String email, String roleCode, UUID branchId) {
		validateShape(roleCode, branchId);
		authorizeChange(actorId, roleCode, branchId);
		if (branchId != null) {
			requireActiveBranch(branchId);
		}
		AccountSummary target = accountQueryService.findByEmail(email).orElseThrow(
				() -> new ResourceNotFoundException("ACCOUNT_NOT_FOUND", "Cuenta no encontrada",
						"No existe una cuenta con ese correo. La persona debe registrarse primero."));
		if (!target.active()) {
			throw new BusinessRuleException("ACCOUNT_NOT_ACTIVE", "Cuenta no activa",
					"La cuenta debe tener el correo verificado y estar activa.");
		}
		if (target.id().equals(actorId)) {
			throw selfChange();
		}
		boolean alreadyAssigned = branchId == null
				? userRoleRepository.existsByUserIdAndRoleCodeAndBranchIdIsNullAndRevokedAtIsNull(target.id(), roleCode)
				: userRoleRepository.existsByUserIdAndRoleCodeAndBranchIdAndRevokedAtIsNull(target.id(), roleCode,
						branchId);
		if (alreadyAssigned) {
			throw alreadyAssigned();
		}
		UserRole assignment;
		try {
			assignment = userRoleRepository.saveAndFlush(new UserRole(target.id(), roleCode, branchId, actorId));
		}
		catch (DataIntegrityViolationException ex) {
			// Otra persona hizo la misma asignacion en el mismo instante
			// (indice unico user_roles_active_uq).
			throw alreadyAssigned();
		}
		auditLogService.record(actorId, "STAFF_ROLE_GRANTED", "user_role", assignment.getId(), branchId, null,
				Map.of("userId", target.id(), "role", roleCode));
		return StaffAssignment.of(assignment, target.alias());
	}

	@Transactional
	public StaffAssignment revoke(UUID actorId, UUID assignmentId) {
		UserRole assignment = userRoleRepository.findById(assignmentId).filter(UserRole::isActive)
				.orElseThrow(() -> new ResourceNotFoundException("ROLE_ASSIGNMENT_NOT_FOUND",
						"Asignación no encontrada", "No existe una asignación vigente con ese identificador."));
		String roleCode = assignment.getRoleCode();
		if (!BRANCH_ROLES.contains(roleCode) && !GLOBAL_ROLES.contains(roleCode)) {
			throw new BusinessRuleException("ROLE_NOT_REVOCABLE", "Rol no revocable aquí",
					"Este rol no se administra desde el panel de personal.");
		}
		authorizeChange(actorId, roleCode, assignment.getBranchId());
		if (assignment.getUserId().equals(actorId)) {
			throw selfChange();
		}
		if (UserRole.GYM_ADMIN.equals(roleCode)) {
			List<UserRole> activeAdmins = userRoleRepository.lockActiveByRole(UserRole.GYM_ADMIN);
			boolean stillActive = activeAdmins.stream().anyMatch(a -> a.getId().equals(assignmentId));
			if (!stillActive) {
				throw new ResourceNotFoundException("ROLE_ASSIGNMENT_NOT_FOUND", "Asignación no encontrada",
						"No existe una asignación vigente con ese identificador.");
			}
			if (activeAdmins.size() <= 1) {
				throw new ConflictException("LAST_GYM_ADMIN", "Último administrador",
						"No se puede revocar al último administrador del gimnasio.");
			}
		}
		Instant now = clock.instant();
		assignment.revoke(actorId, now);
		auditLogService.record(actorId, "STAFF_ROLE_REVOKED", "user_role", assignment.getId(),
				assignment.getBranchId(), Map.of("userId", assignment.getUserId(), "role", roleCode), null);
		String alias = accountQueryService.aliasesOf(List.of(assignment.getUserId())).get(assignment.getUserId());
		return StaffAssignment.of(assignment, alias);
	}

	/** Rol conocido y combinacion rol/sede coherente (400). */
	private static void validateShape(String roleCode, UUID branchId) {
		if (BRANCH_ROLES.contains(roleCode)) {
			if (branchId == null) {
				throw new BusinessRuleException("BRANCH_REQUIRED", "Falta la sede",
						"Este rol se asigna en una sede: indica branchId.");
			}
		}
		else if (GLOBAL_ROLES.contains(roleCode)) {
			if (branchId != null) {
				throw new BusinessRuleException("BRANCH_NOT_ALLOWED", "Rol global",
						"Este rol vale en todo el gimnasio: no se indica sede.");
			}
		}
		else {
			throw new BusinessRuleException("ROLE_NOT_ASSIGNABLE", "Rol no asignable",
					"Desde aquí solo se asignan RECEPTIONIST, BRANCH_ADMIN, MODERATOR y GYM_ADMIN.");
		}
	}

	/**
	 * Con staff.roles.assign GLOBAL (GYM_ADMIN) se puede todo lo anterior.
	 * Si no, solo RECEPTIONIST en una sede donde se tenga el permiso.
	 * Asi nadie otorga un rol superior al suyo.
	 */
	private void authorizeChange(UUID actorId, String roleCode, UUID branchId) {
		if (authorizationQueryService.hasPermission(actorId, Permissions.STAFF_ROLES_ASSIGN, null)) {
			return;
		}
		if (UserRole.RECEPTIONIST.equals(roleCode) && branchId != null) {
			accessControl.requireInBranch(actorId, Permissions.STAFF_ROLES_ASSIGN, branchId);
			return;
		}
		accessControl.requireGlobal(actorId, Permissions.STAFF_ROLES_ASSIGN);
	}

	private void requireActiveBranch(UUID branchId) {
		Branch branch = branchRepository.findById(branchId).orElseThrow(() -> new ResourceNotFoundException(
				"BRANCH_NOT_FOUND", "Sede no encontrada", "No existe una sede con ese identificador."));
		if (branch.getStatus() != BranchStatus.ACTIVE) {
			throw new BusinessRuleException("BRANCH_INACTIVE", "Sede inactiva",
					"No se asigna personal a una sede inactiva.");
		}
	}

	private static BusinessRuleException selfChange() {
		return new BusinessRuleException("SELF_ROLE_CHANGE", "Cambio sobre uno mismo",
				"Nadie puede asignarse ni quitarse roles a sí mismo: debe hacerlo otro administrador.");
	}

	private static ConflictException alreadyAssigned() {
		return new ConflictException("ROLE_ALREADY_ASSIGNED", "Rol ya asignado",
				"Esa persona ya tiene ese rol vigente en esa sede.");
	}

	public record StaffAssignment(UUID id, UUID userId, String alias, String role, UUID branchId, Instant grantedAt,
			Instant revokedAt) {

		static StaffAssignment of(UserRole role, String alias) {
			return new StaffAssignment(role.getId(), role.getUserId(), alias, role.getRoleCode(), role.getBranchId(),
					role.getGrantedAt(), role.getRevokedAt());
		}

	}

}
