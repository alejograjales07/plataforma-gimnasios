package co.gymplatform.gymmanagement.application;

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

	public RoleAssignmentService(UserRoleRepository userRoleRepository) {
		this.userRoleRepository = userRoleRepository;
	}

	/** Asigna el rol MEMBER a una cuenta recien creada (lo hace el sistema). */
	@Transactional(propagation = Propagation.MANDATORY)
	public void grantMemberRole(UUID userId) {
		userRoleRepository.save(new UserRole(userId, UserRole.MEMBER, null, null));
	}

}
