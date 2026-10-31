package co.gymplatform.identity.application;

import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.identity.domain.Profile;
import co.gymplatform.identity.domain.User;
import co.gymplatform.identity.infrastructure.ProfileRepository;
import co.gymplatform.identity.infrastructure.UserRepository;
import co.gymplatform.shared.error.UnauthorizedException;

/** Datos basicos de la persona autenticada (para GET /api/v1/me). */
@Service
public class CurrentUserService {

	private final UserRepository userRepository;
	private final ProfileRepository profileRepository;

	public CurrentUserService(UserRepository userRepository, ProfileRepository profileRepository) {
		this.userRepository = userRepository;
		this.profileRepository = profileRepository;
	}

	@Transactional(readOnly = true)
	public CurrentUser describe(AuthenticatedUser principal) {
		UUID userId = principal.userId();
		User user = userRepository.findById(userId).orElseThrow(() -> new UnauthorizedException(
				"UNAUTHENTICATED", "No autenticado", "Debes iniciar sesión para acceder a este recurso."));
		String alias = profileRepository.findById(userId).map(Profile::getAlias).orElse(null);
		return new CurrentUser(userId, user.getEmail(), alias, principal.roles(), principal.permissions());
	}

	public record CurrentUser(UUID id, String email, String alias, Set<String> roles, Set<String> permissions) {
	}

}
