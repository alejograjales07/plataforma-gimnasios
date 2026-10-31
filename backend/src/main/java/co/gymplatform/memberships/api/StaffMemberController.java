package co.gymplatform.memberships.api;

import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.identity.application.AuthenticatedUser;
import co.gymplatform.identity.domain.DocumentType;
import co.gymplatform.memberships.application.MemberLinkService;
import co.gymplatform.memberships.application.MemberLinkService.Decision;
import co.gymplatform.memberships.application.MemberLinkService.LinkCandidate;
import co.gymplatform.memberships.application.MemberLinkService.VerificationView;
import co.gymplatform.memberships.domain.VerificationStatus;

/**
 * Operaciones de recepcion sobre clientes. La busqueda usa POST para que el
 * correo no quede en la URL (ni en registros de servidores o proxies).
 */
@RestController
public class StaffMemberController {

	private final MemberLinkService memberLinkService;

	public StaffMemberController(MemberLinkService memberLinkService) {
		this.memberLinkService = memberLinkService;
	}

	/** POST /api/v1/staff/members/lookup -> cuenta por correo o alias exactos. */
	@PostMapping("/api/v1/staff/members/lookup")
	public LinkCandidate lookup(@AuthenticationPrincipal AuthenticatedUser user,
			@Valid @RequestBody LookupRequest request) {
		return memberLinkService.lookup(user.userId(), request.branchId(), request.query());
	}

	/** POST /api/v1/staff/members/{userId}/verification -> vincular o rechazar. */
	@PostMapping("/api/v1/staff/members/{userId}/verification")
	public VerificationView decide(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID userId,
			@Valid @RequestBody DecisionRequest request) {
		return memberLinkService.decide(user.userId(), request.branchId(), userId, new Decision(request.decision(),
				request.documentType(), request.documentNumber(), request.externalClientId(), request.notes()));
	}

	/** GET /api/v1/me/verification -> estado de vinculacion de mi cuenta. */
	@GetMapping("/api/v1/me/verification")
	public VerificationView myStatus(@AuthenticationPrincipal AuthenticatedUser user) {
		return memberLinkService.myStatus(user.userId());
	}

	public record LookupRequest(
			@NotNull(message = "La sede es obligatoria")
			UUID branchId,

			@NotBlank(message = "Escribe el correo o el alias exacto")
			@Size(max = 254, message = "La búsqueda es demasiado larga")
			String query) {

		@Override
		public String toString() {
			return "LookupRequest[branchId=" + branchId + "]";
		}

	}

	public record DecisionRequest(
			@NotNull(message = "La sede es obligatoria")
			UUID branchId,

			@NotNull(message = "La decisión es obligatoria")
			VerificationStatus decision,

			DocumentType documentType,

			@Size(max = 40, message = "El número de documento es demasiado largo")
			String documentNumber,

			@Size(max = 60, message = "El identificador externo es demasiado largo")
			String externalClientId,

			@Size(max = 500, message = "Las notas son demasiado largas")
			String notes) {

		/** Nunca imprimir el numero de documento en registros. */
		@Override
		public String toString() {
			return "DecisionRequest[branchId=" + branchId + ", decision=" + decision + "]";
		}

	}

}
