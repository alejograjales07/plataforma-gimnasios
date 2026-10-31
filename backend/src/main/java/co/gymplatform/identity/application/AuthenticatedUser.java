package co.gymplatform.identity.application;

import java.util.Set;
import java.util.UUID;

/**
 * La persona autenticada en la peticion actual. Se obtiene en los
 * controladores con @AuthenticationPrincipal AuthenticatedUser.
 */
public record AuthenticatedUser(UUID userId, UUID sessionId, Set<String> roles, Set<String> permissions) {

	public boolean hasPermission(String permission) {
		return permissions.contains(permission);
	}

}
