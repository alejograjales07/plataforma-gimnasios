package co.gymplatform.gymmanagement.application;

import java.util.UUID;

import org.springframework.stereotype.Component;

import co.gymplatform.shared.error.ForbiddenException;

/**
 * Punto UNICO para exigir permisos en los servicios (Diseno 02).
 *
 * Se consulta la base de datos en el momento de la operacion, asi que
 * quitar un rol tiene efecto inmediato. Las reglas se aplican en el
 * BACKEND: ocultar un boton en la app nunca es una medida de seguridad.
 */
@Component
public class AccessControl {

	private final AuthorizationQueryService authorizationQueryService;

	public AccessControl(AuthorizationQueryService authorizationQueryService) {
		this.authorizationQueryService = authorizationQueryService;
	}

	/** Exige un permiso valido en TODO el gimnasio (rol global). */
	public void requireGlobal(UUID userId, String permission) {
		if (!authorizationQueryService.hasPermission(userId, permission, null)) {
			throw forbidden();
		}
	}

	/** Exige un permiso en una sede concreta (rol global o rol de esa sede). */
	public void requireInBranch(UUID userId, String permission, UUID branchId) {
		if (!authorizationQueryService.hasPermission(userId, permission, branchId)) {
			throw forbidden();
		}
	}

	/** Exige el permiso en todo el gimnasio o en al menos una sede. */
	public void requireAnywhere(UUID userId, String permission) {
		if (!authorizationQueryService.hasPermissionAnywhere(userId, permission)) {
			throw forbidden();
		}
	}

	private static ForbiddenException forbidden() {
		return new ForbiddenException("FORBIDDEN", "Acceso denegado", "No tienes permiso para realizar esta acción.");
	}

}
