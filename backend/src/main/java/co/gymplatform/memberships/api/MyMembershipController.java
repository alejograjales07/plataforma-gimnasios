package co.gymplatform.memberships.api;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.identity.application.AuthenticatedUser;
import co.gymplatform.memberships.application.MembershipStatusService;
import co.gymplatform.memberships.application.MembershipStatusService.MyMembership;

/** Mi membresia: estado, vencimiento y la siguiente ya pagada. */
@RestController
public class MyMembershipController {

	private final MembershipStatusService membershipStatusService;

	public MyMembershipController(MembershipStatusService membershipStatusService) {
		this.membershipStatusService = membershipStatusService;
	}

	/** GET /api/v1/me/membership */
	@GetMapping("/api/v1/me/membership")
	public MyMembership myMembership(@AuthenticationPrincipal AuthenticatedUser user) {
		return membershipStatusService.describe(user.userId());
	}

}
