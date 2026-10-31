package co.gymplatform.identity.api;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.identity.application.AuthenticatedUser;
import co.gymplatform.identity.application.CurrentUserService;
import co.gymplatform.identity.application.CurrentUserService.CurrentUser;

@RestController
@RequestMapping("/api/v1/me")
public class MeController {

	private final CurrentUserService currentUserService;

	public MeController(CurrentUserService currentUserService) {
		this.currentUserService = currentUserService;
	}

	/** GET /api/v1/me -> quien soy, con mis roles y permisos vigentes. */
	@GetMapping
	public CurrentUser me(@AuthenticationPrincipal AuthenticatedUser user) {
		return currentUserService.describe(user);
	}

}
