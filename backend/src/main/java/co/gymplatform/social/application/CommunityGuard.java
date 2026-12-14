package co.gymplatform.social.application;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.memberships.application.MembershipStatusService;
import co.gymplatform.moderation.application.RestrictionQueryService;
import co.gymplatform.shared.error.ForbiddenException;

/**
 * Puerta de entrada a la comunidad (Diseno 06, secciones 2 y 9). Se aplica
 * en el BACKEND en cada operacion; la app no decide quien entra.
 *
 * - requireMember: leer. Miembros vinculados en recepcion. Desde el
 *   2026-12-14 (Diseno 10, seccion 9) no hace falta la membresia vigente,
 *   salvo que el gimnasio encienda "communityRequiresActiveMembership".
 * - requireCanParticipate: publicar, comentar, dar "me gusta", invitar.
 *   Ademas exige no tener una restriccion de moderacion vigente.
 */
@Component
public class CommunityGuard {

	private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("d 'de' MMMM 'a las' HH:mm",
			Locale.forLanguageTag("es-CO"));

	private final MembershipStatusService membershipStatusService;
	private final RestrictionQueryService restrictionQueryService;
	private final GymSettingsQueryService gymSettingsQueryService;

	public CommunityGuard(MembershipStatusService membershipStatusService,
			RestrictionQueryService restrictionQueryService, GymSettingsQueryService gymSettingsQueryService) {
		this.membershipStatusService = membershipStatusService;
		this.restrictionQueryService = restrictionQueryService;
		this.gymSettingsQueryService = gymSettingsQueryService;
	}

	public void requireMember(UUID userId) {
		if (gymSettingsQueryService.rules().communityRequiresActiveMembership()) {
			membershipStatusService.requireActiveMember(userId);
		}
		else {
			membershipStatusService.requireLinkedMember(userId);
		}
	}

	public void requireCanParticipate(UUID userId) {
		requireMember(userId);
		requireNotRestricted(userId);
	}

	/** Para quien no necesita membresia (personal que comenta noticias) pero si puede estar restringido. */
	public void requireNotRestricted(UUID userId) {
		Optional<Instant> until = restrictionQueryService.activeRestrictionUntil(userId);
		if (until.isPresent()) {
			String when = DATE_TIME.format(until.get().atZone(gymSettingsQueryService.gymZone()));
			throw new ForbiddenException("USER_RESTRICTED", "Cuenta restringida",
					"Tu cuenta está restringida hasta el " + when
							+ ". Puedes leer, pero no publicar, comentar, dar me gusta ni enviar solicitudes.");
		}
	}

}
