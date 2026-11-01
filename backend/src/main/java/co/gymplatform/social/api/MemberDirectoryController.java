package co.gymplatform.social.api;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.identity.application.AuthenticatedUser;
import co.gymplatform.social.application.MemberDirectoryService;
import co.gymplatform.social.application.MemberDirectoryService.MemberProfile;
import co.gymplatform.social.application.MemberDirectoryService.MemberSummary;

/** Perfiles y busqueda de miembros de la comunidad. */
@RestController
public class MemberDirectoryController {

	private final MemberDirectoryService directoryService;

	public MemberDirectoryController(MemberDirectoryService directoryService) {
		this.directoryService = directoryService;
	}

	/** GET /api/v1/members?aliasPrefix=ana -> hasta 10 alias. */
	@GetMapping("/api/v1/members")
	public List<MemberSummary> search(@AuthenticationPrincipal AuthenticatedUser user,
			@RequestParam(defaultValue = "") String aliasPrefix) {
		return directoryService.search(user.userId(), aliasPrefix);
	}

	/** GET /api/v1/members/{alias} -> perfil publico y relacion conmigo. */
	@GetMapping("/api/v1/members/{alias}")
	public MemberProfile profile(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String alias) {
		return directoryService.viewProfile(user.userId(), alias);
	}

}
