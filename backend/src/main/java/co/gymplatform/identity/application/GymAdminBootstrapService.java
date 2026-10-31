package co.gymplatform.identity.application;

import java.util.Locale;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.AuthorizationQueryService;
import co.gymplatform.gymmanagement.application.RoleAssignmentService;
import co.gymplatform.gymmanagement.domain.UserRole;
import co.gymplatform.identity.domain.User;
import co.gymplatform.identity.domain.UserStatus;
import co.gymplatform.identity.infrastructure.UserRepository;
import co.gymplatform.shared.audit.AuditLogService;

/**
 * Crea el PRIMER administrador del gimnasio (Diseno 02, seccion "primer GYM_ADMIN").
 *
 * Reglas de seguridad:
 * - Solo se ejecuta con un comando en el servidor (no existe endpoint para esto).
 * - Solo funciona si NO existe ningun GYM_ADMIN vigente: no sirve como puerta trasera.
 * - La cuenta debe existir y tener el correo verificado (estado ACTIVE).
 */
@Service
public class GymAdminBootstrapService {

	private final UserRepository userRepository;
	private final RoleAssignmentService roleAssignmentService;
	private final AuthorizationQueryService authorizationQueryService;
	private final AuditLogService auditLogService;

	public GymAdminBootstrapService(UserRepository userRepository, RoleAssignmentService roleAssignmentService,
			AuthorizationQueryService authorizationQueryService, AuditLogService auditLogService) {
		this.userRepository = userRepository;
		this.roleAssignmentService = roleAssignmentService;
		this.authorizationQueryService = authorizationQueryService;
		this.auditLogService = auditLogService;
	}

	@Transactional
	public BootstrapResult grantFirstGymAdmin(String email) {
		if (authorizationQueryService.anyActiveAssignmentOf(UserRole.GYM_ADMIN)) {
			return BootstrapResult.ADMIN_ALREADY_EXISTS;
		}
		User user = userRepository.findByEmail(email.strip().toLowerCase(Locale.ROOT)).orElse(null);
		if (user == null) {
			return BootstrapResult.USER_NOT_FOUND;
		}
		if (user.getStatus() != UserStatus.ACTIVE) {
			return BootstrapResult.USER_NOT_ACTIVE;
		}
		roleAssignmentService.grantGymAdmin(user.getId());
		auditLogService.record(null, "GYM_ADMIN_BOOTSTRAPPED", "user", user.getId());
		return BootstrapResult.GRANTED;
	}

	public enum BootstrapResult {
		GRANTED,
		ADMIN_ALREADY_EXISTS,
		USER_NOT_FOUND,
		USER_NOT_ACTIVE
	}

}
