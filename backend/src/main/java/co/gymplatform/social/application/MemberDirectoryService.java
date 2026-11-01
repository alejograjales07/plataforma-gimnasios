package co.gymplatform.social.application;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.identity.application.ProfileService;
import co.gymplatform.identity.application.ProfileService.PublicProfile;
import co.gymplatform.memberships.application.MembershipStatusService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ResourceNotFoundException;
import co.gymplatform.shared.error.TooManyRequestsException;
import co.gymplatform.shared.ratelimit.RateLimiter;
import co.gymplatform.social.domain.Relationship;

/**
 * Perfiles y busqueda de miembros en la comunidad (Diseno 06, seccion 8).
 *
 * - Solo para miembros activos.
 * - Solo se muestran cuentas VINCULADAS y solo su alias y biografia.
 * - Con un bloqueo de por medio (en cualquier direccion) el perfil "no
 *   existe": 404, igual que un alias inexistente.
 */
@Service
public class MemberDirectoryService {

	static final int MAX_RESULTS = 10;
	static final int SEARCHES_PER_MINUTE = 30;
	private static final Pattern PREFIX = Pattern.compile("^[a-z0-9_.]{3,30}$");

	private final CommunityGuard communityGuard;
	private final ProfileService profileService;
	private final MembershipStatusService membershipStatusService;
	private final SocialGraph socialGraph;
	private final RateLimiter rateLimiter;

	public MemberDirectoryService(CommunityGuard communityGuard, ProfileService profileService,
			MembershipStatusService membershipStatusService, SocialGraph socialGraph, RateLimiter rateLimiter) {
		this.communityGuard = communityGuard;
		this.profileService = profileService;
		this.membershipStatusService = membershipStatusService;
		this.socialGraph = socialGraph;
		this.rateLimiter = rateLimiter;
	}

	@Transactional(readOnly = true)
	public MemberProfile viewProfile(UUID viewerId, String alias) {
		communityGuard.requireMember(viewerId);
		PublicProfile profile = profileService.findByAlias(alias).orElseThrow(MemberDirectoryService::notFound);
		UUID target = profile.userId();
		if (!target.equals(viewerId)
				&& (!membershipStatusService.isVerified(target) || socialGraph.isBlockedEitherWay(viewerId, target))) {
			throw notFound();
		}
		return new MemberProfile(profile.alias(), profile.bio(), socialGraph.relationship(viewerId, target));
	}

	@Transactional(readOnly = true)
	public List<MemberSummary> search(UUID viewerId, String aliasPrefix) {
		communityGuard.requireMember(viewerId);
		if (rateLimiter.tryAcquire("member-search|" + viewerId, SEARCHES_PER_MINUTE, Duration.ofMinutes(1))
				.isPresent()) {
			throw new TooManyRequestsException("Hiciste demasiadas búsquedas seguidas. Espera un momento.");
		}
		String prefix = aliasPrefix == null ? "" : aliasPrefix.strip().toLowerCase(Locale.ROOT);
		if (!PREFIX.matcher(prefix).matches()) {
			throw new BusinessRuleException("INVALID_ALIAS_PREFIX", "Búsqueda no válida",
					"Escribe al menos 3 caracteres del alias (letras, números, _ o .).");
		}
		// Se piden mas candidatos de los que se muestran porque algunos se descartan.
		List<PublicProfile> candidates = profileService.searchByAliasPrefix(prefix, MAX_RESULTS * 3);
		Set<UUID> verified = membershipStatusService
				.verifiedAmong(candidates.stream().map(PublicProfile::userId).toList());
		Set<UUID> blocked = socialGraph.blockedEitherWayWith(viewerId);
		return candidates.stream()
				.filter(p -> !p.userId().equals(viewerId))
				.filter(p -> verified.contains(p.userId()))
				.filter(p -> !blocked.contains(p.userId()))
				.limit(MAX_RESULTS)
				.map(p -> new MemberSummary(p.alias()))
				.toList();
	}

	private static ResourceNotFoundException notFound() {
		return new ResourceNotFoundException("MEMBER_NOT_FOUND", "Miembro no encontrado",
				"No encontramos a ningún miembro con ese alias.");
	}

	/** Lo que se ve de otra persona: alias, biografia y la relacion conmigo. */
	public record MemberProfile(String alias, String bio, Relationship relationship) {
	}

	public record MemberSummary(String alias) {
	}

}
