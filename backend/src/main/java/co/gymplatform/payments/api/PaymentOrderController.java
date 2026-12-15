package co.gymplatform.payments.api;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.identity.application.AuthenticatedUser;
import co.gymplatform.payments.application.PaymentOrderService;
import co.gymplatform.payments.application.PaymentOrderService.CreatedOrder;
import co.gymplatform.payments.application.PaymentOrderService.OrderView;
import co.gymplatform.payments.application.PaymentStatusService;
import co.gymplatform.payments.application.gateway.GatewayUnavailableException;
import co.gymplatform.shared.error.ServiceUnavailableException;

/** Mis compras en linea. */
@RestController
@RequestMapping("/api/v1/me/payment-orders")
public class PaymentOrderController {

	private final PaymentOrderService orderService;
	private final PaymentStatusService statusService;

	public PaymentOrderController(PaymentOrderService orderService, PaymentStatusService statusService) {
		this.orderService = orderService;
		this.statusService = statusService;
	}

	/**
	 * Pregunta a la pasarela como va mi pago (por si cerre el navegador sin
	 * volver) y devuelve la orden actualizada.
	 */
	@PostMapping("/{id}/refresh")
	public OrderView refresh(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		orderService.get(user.userId(), id); // 404 si no es mia
		try {
			statusService.refresh(id);
		}
		catch (GatewayUnavailableException ex) {
			throw new ServiceUnavailableException("PAYMENT_STATUS_UNAVAILABLE", "No pudimos consultar tu pago",
					"La pasarela de pagos no respondió. Inténtalo de nuevo en unos minutos.");
		}
		return orderService.get(user.userId(), id);
	}

	/** Crea la orden con el precio del plan y devuelve el enlace de pago (solo esta vez). */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public CreatedOrder create(@AuthenticationPrincipal AuthenticatedUser user,
			@Valid @RequestBody NewOrderRequest request) {
		return orderService.create(user.userId(), request.planId(), request.branchId());
	}

	/** Cancela mi pago pendiente. 409 si ya termino. */
	@PostMapping("/{id}/cancel")
	public OrderView cancel(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		return orderService.cancel(user.userId(), id);
	}

	@GetMapping
	public List<OrderView> mine(@AuthenticationPrincipal AuthenticatedUser user) {
		return orderService.mine(user.userId());
	}

	@GetMapping("/{id}")
	public OrderView get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		return orderService.get(user.userId(), id);
	}

	/** El precio NO se envia: lo fija el servidor. */
	public record NewOrderRequest(
			@NotNull(message = "Elige el plan") UUID planId,
			@NotNull(message = "Elige tu sede") UUID branchId) {
	}

}
