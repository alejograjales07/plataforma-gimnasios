package co.gymplatform.social.application;

import java.util.UUID;

import org.springframework.stereotype.Component;

import co.gymplatform.memberships.application.MembershipStatusService;

/**
 * Puerta de entrada a la comunidad (Diseno 06, seccion 2): solo miembros
 * activos (vinculados y con membresia vigente). Se aplica en el BACKEND en
 * cada operacion; la app no decide quien entra.
 */
@Component
public class CommunityGuard {

	private final MembershipStatusService membershipStatusService;

	public CommunityGuard(MembershipStatusService membershipStatusService) {
		this.membershipStatusService = membershipStatusService;
	}

	public void requireMember(UUID userId) {
		membershipStatusService.requireActiveMember(userId);
	}

}
