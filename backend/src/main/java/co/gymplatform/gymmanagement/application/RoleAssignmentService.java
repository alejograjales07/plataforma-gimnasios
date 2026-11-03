package co.gymplatform.gymmanagement.application;

import java.time.Clock;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.domain.UserRole;
import co.gymplatform.gymmanagement.infrastructure.UserRoleRepository;

/**
 * Servicio PUBLICO del modulo gymmanagement para asignar roles.
 * Otros modulos (por ejemplo identity) lo usan en lugar de tocar
 * directamente la tabla user_roles (Diseno 05, reglas entre modulos).
 */
@Service
public class RoleAssignmentService {

	private final UserRoleRepository userRoleRepository;
	private final Clock clock;

	public RoleAssignmentService(UserRoleRepository userRoleRepository, Clock clock) {
		this.userRoleRepository = userRoleRepository;
		this.clock = clock;
	}

	/** Asigna el rol MEMBER a una cuenta recien creada (lo hace el sistema). */
	@Transactional(propagation = Propagation.MANDATORY)
	public void grantMemberRole(UUID userId) {
		userRoleRepository.save(new UserRole(userId, UserRole.MEMBER, null, null));
	}

	/**
	 * Asigna GYM_ADMIN (rol global). Solo lo usa el comando de instalacion;
	 * las asignaciones posteriores se haran desde el panel con staff.roles.assign.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void grantGymAdmin(UUID userId) {
		userRoleRepository.save(new UserRole(userId, UserRole.GYM_ADMIN, null, null));
	}

	/**
	 * Rol INSTRUCTOR en una sede. Solo lo usa el modulo de clases al aprobar a
	 * un instructor (quien llama ya valido instructors.authorize). Si ya lo
	 * tiene, no hace nada. Se envia de inmediato a la base de datos porque los
	 * permisos se consultan con SQL directo.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void grantInstructorRole(UUID userId, UUID branchId, UUID grantedBy) {
		if (!userRoleRepository.existsByUserIdAndRoleCodeAndBranchIdAndRevokedAtIsNull(userId, UserRole.INSTRUCTOR,
				branchId)) {
			userRoleRepository.saveAndFlush(new UserRole(userId, UserRole.INSTRUCTOR, branchId, grantedBy));
		}
	}

	/** Quita el rol INSTRUCTOR en una sede (al revocar la autorizacion). Si no lo tiene, no hace nada. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void revokeInstructorRole(UUID userId, UUID branchId, UUID revokedBy) {
		userRoleRepository.findFirstByUserIdAndRoleCodeAndBranchIdAndRevokedAtIsNull(userId, UserRole.INSTRUCTOR, branchId)
				.ifPresent(role -> {
					role.revoke(revokedBy, clock.instant());
					userRoleRepository.flush();
				});
	}

}
