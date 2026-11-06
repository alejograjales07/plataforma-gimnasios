package co.gymplatform.memberships.api;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.identity.application.AuthenticatedUser;
import co.gymplatform.memberships.application.ReceptionService;
import co.gymplatform.memberships.application.ReceptionService.ExpiringMember;
import co.gymplatform.memberships.application.ReceptionService.MemberSummary;

/** Herramientas de recepcion: por vencer y ficha del miembro. Los permisos los exige el servicio. */
@RestController
public class ReceptionController {

	private final ReceptionService receptionService;

	public ReceptionController(ReceptionService receptionService) {
		this.receptionService = receptionService;
	}

	/** GET /api/v1/staff/memberships/expiring?branchId=...[&days=7] */
	@GetMapping("/api/v1/staff/memberships/expiring")
	public List<ExpiringMember> expiring(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam UUID branchId,
			@RequestParam(required = false) Integer days) {
		return receptionService.expiring(user.userId(), branchId, days);
	}

	/** GET /api/v1/staff/members/{userId}/summary?branchId=... */
	@GetMapping("/api/v1/staff/members/{userId}/summary")
	public MemberSummary summary(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID userId,
			@RequestParam UUID branchId) {
		return receptionService.summary(user.userId(), branchId, userId);
	}

}
