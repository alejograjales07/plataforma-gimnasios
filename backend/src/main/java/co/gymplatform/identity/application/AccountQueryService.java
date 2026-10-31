package co.gymplatform.identity.application;

import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.identity.domain.Profile;
import co.gymplatform.identity.domain.UserStatus;
import co.gymplatform.identity.infrastructure.ProfileRepository;
import co.gymplatform.identity.infrastructure.UserRepository;

/**
 * Servicio PUBLICO del modulo identity para que otros modulos consulten
 * cuentas sin tocar sus tablas (Diseno 05, reglas entre modulos).
 * Solo expone lo minimo: identificador, alias y si la cuenta esta activa.
 * Nunca devuelve datos privados (documento, nombres, telefono).
 */
@Service
public class AccountQueryService {

	private final UserRepository userRepository;
	private final ProfileRepository profileRepository;

	public AccountQueryService(UserRepository userRepository, ProfileRepository profileRepository) {
		this.userRepository = userRepository;
		this.profileRepository = profileRepository;
	}

	/** Busca por correo EXACTO (sin distinguir mayusculas). Sin busquedas parciales. */
	@Transactional(readOnly = true)
	public Optional<AccountSummary> findByEmail(String email) {
		if (email == null || email.isBlank()) {
			return Optional.empty();
		}
		return userRepository.findByEmail(email.strip().toLowerCase(Locale.ROOT))
				.map(user -> new AccountSummary(user.getId(),
						profileRepository.findById(user.getId()).map(Profile::getAlias).orElse(null),
						user.getStatus() == UserStatus.ACTIVE));
	}

	@Transactional(readOnly = true)
	public Optional<AccountSummary> findById(UUID userId) {
		return userRepository.findById(userId).map(user -> new AccountSummary(user.getId(),
				profileRepository.findById(user.getId()).map(Profile::getAlias).orElse(null),
				user.getStatus() == UserStatus.ACTIVE));
	}

	/** Alias publicos de varias cuentas (las que no tengan perfil no aparecen). */
	@Transactional(readOnly = true)
	public Map<UUID, String> aliasesOf(Collection<UUID> userIds) {
		return profileRepository.findAllById(userIds).stream()
				.collect(Collectors.toMap(Profile::getUserId, Profile::getAlias));
	}

	public record AccountSummary(UUID id, String alias, boolean active) {
	}

}
