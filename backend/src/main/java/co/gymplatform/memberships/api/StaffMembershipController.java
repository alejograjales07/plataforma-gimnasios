package co.gymplatform.memberships.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.identity.application.AuthenticatedUser;
import co.gymplatform.memberships.application.MembershipSalesService;
import co.gymplatform.memberships.application.MembershipSalesService.Sale;
import co.gymplatform.memberships.application.MembershipView;
import co.gymplatform.memberships.domain.PaymentMethod;

/** Recepcion: vender, anular y consultar membresias. Permisos en el servicio. */
@RestController
public class StaffMembershipController {

	private final MembershipSalesService salesService;

	public StaffMembershipController(MembershipSalesService salesService) {
		this.salesService = salesService;
	}

	/** POST /api/v1/staff/memberships -> registra una membresia pagada (201). */
	@PostMapping("/api/v1/staff/memberships")
	@ResponseStatus(HttpStatus.CREATED)
	public MembershipView register(@AuthenticationPrincipal AuthenticatedUser user,
			@Valid @RequestBody RegisterMembershipRequest request) {
		return salesService.register(user.userId(), new Sale(request.branchId(), request.userId(), request.planId(),
				request.homeBranchId(), request.paymentMethod(), request.paymentReference(), request.startDate(),
				request.visitsUsed()));
	}

	/** POST /api/v1/staff/memberships/{id}/cancel -> anula con motivo. */
	@PostMapping("/api/v1/staff/memberships/{id}/cancel")
	public MembershipView cancel(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@Valid @RequestBody CancelMembershipRequest request) {
		return salesService.cancel(user.userId(), id, request.reason());
	}

	/** GET /api/v1/staff/members/{userId}/memberships?branchId=... -> historial. */
	@GetMapping("/api/v1/staff/members/{userId}/memberships")
	public List<MembershipView> history(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID userId,
			@RequestParam UUID branchId) {
		return salesService.history(user.userId(), branchId, userId);
	}

	public record RegisterMembershipRequest(
			@NotNull(message = "La sede de venta es obligatoria")
			UUID branchId,

			@NotNull(message = "El cliente es obligatorio")
			UUID userId,

			@NotNull(message = "El plan es obligatorio")
			UUID planId,

			UUID homeBranchId,

			/** CASH (efectivo), TRANSFER (transferencia) o CARD (datafono). Obligatorio salvo en cargas manuales. */
			PaymentMethod paymentMethod,

			/** Numero del comprobante; obligatorio para transferencias. */
			@Size(max = 100, message = "La referencia de pago es demasiado larga")
			String paymentReference,

			/** Solo para cargar una membresia que el cliente ya tenia. */
			LocalDate startDate,

			/** Solo para cargar una ticketera ya empezada. */
			Integer visitsUsed) {
	}

	public record CancelMembershipRequest(
			@NotBlank(message = "El motivo es obligatorio")
			@Size(max = 500, message = "El motivo es demasiado largo")
			String reason) {
	}

}
