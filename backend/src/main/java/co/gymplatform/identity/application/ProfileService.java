package co.gymplatform.identity.application;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.identity.domain.Profile;
import co.gymplatform.identity.infrastructure.ProfileRepository;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.UnauthorizedException;
import co.gymplatform.shared.text.PlainText;

/**
 * Servicio PUBLICO de perfiles visibles en la comunidad (Diseno 01, 3.5).
 * Solo maneja datos publicos: alias y biografia. Nunca nombres, correo,
 * telefono ni documento.
 */
@Service
public class ProfileService {

	static final int MAX_BIO_LENGTH = 300;

	private final ProfileRepository profileRepository;

	public ProfileService(ProfileRepository profileRepository) {
		this.profileRepository = profileRepository;
	}

	@Transactional(readOnly = true)
	public Optional<PublicProfile> findByAlias(String alias) {
		if (alias == null || alias.isBlank()) {
			return Optional.empty();
		}
		return profileRepository.findByAlias(alias.strip().toLowerCase(Locale.ROOT)).map(PublicProfile::from);
	}

	@Transactional(readOnly = true)
	public Optional<PublicProfile> findByUserId(UUID userId) {
		return profileRepository.findById(userId).map(PublicProfile::from);
	}

	/** El prefijo ya debe venir validado y en minusculas. */
	@Transactional(readOnly = true)
	public List<PublicProfile> searchByAliasPrefix(String prefix, int limit) {
		return profileRepository.searchByAliasPrefix(prefix, limit).stream().map(PublicProfile::from).toList();
	}

	@Transactional
	public PublicProfile updateBio(UUID userId, String bio) {
		Profile profile = profileRepository.findById(userId).orElseThrow(() -> new UnauthorizedException(
				"UNAUTHENTICATED", "No autenticado", "Debes iniciar sesión para acceder a este recurso."));
		String clean = PlainText.clean(bio);
		if (clean != null && clean.length() > MAX_BIO_LENGTH) {
			throw new BusinessRuleException("BIO_TOO_LONG", "Biografía demasiado larga",
					"La biografía admite hasta " + MAX_BIO_LENGTH + " caracteres.");
		}
		profile.changeBio(clean);
		return PublicProfile.from(profile);
	}

	public record PublicProfile(UUID userId, String alias, String bio) {

		static PublicProfile from(Profile profile) {
			return new PublicProfile(profile.getUserId(), profile.getAlias(), profile.getBio());
		}

	}

}
