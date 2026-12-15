package co.gymplatform.payments.application;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import co.gymplatform.payments.application.PaymentOrderService.Order;
import co.gymplatform.payments.application.gateway.GatewayNotification;
import co.gymplatform.payments.application.gateway.GatewayUnavailableException;
import co.gymplatform.payments.application.gateway.PaymentGateway;

/**
 * Pregunta a la pasarela el estado de una orden y, si ya termino, lo aplica
 * por el mismo camino que una confirmacion (PaymentConfirmationService: monto,
 * moneda, una sola vez y avisos).
 *
 * Sin transaccion propia a proposito: no se deja una transaccion abierta
 * mientras se espera la respuesta de la pasarela por internet.
 */
@Service
public class PaymentStatusService {

	private static final Logger log = LoggerFactory.getLogger(PaymentStatusService.class);

	/** Estados que todavia pueden cambiar por un pago (un rechazo se puede reintentar en la pasarela). */
	private static final Set<String> OPEN = Set.of("PENDING", "EXPIRED", "CANCELLED", "DECLINED");

	private final PaymentOrderService orderService;
	private final PaymentConfirmationService confirmationService;
	private final Map<String, PaymentGateway> gateways;

	public PaymentStatusService(PaymentOrderService orderService, PaymentConfirmationService confirmationService,
			List<PaymentGateway> gateways) {
		this.orderService = orderService;
		this.confirmationService = confirmationService;
		this.gateways = gateways.stream().collect(Collectors.toMap(PaymentGateway::code, Function.identity()));
	}

	/**
	 * @return lo que hizo la confirmacion (APPROVED, DECLINED, DUPLICATE...) o
	 *         vacio si no habia nada que aplicar
	 * @throws GatewayUnavailableException si no se pudo consultar la pasarela
	 */
	public Optional<String> refresh(UUID orderId) {
		Order order = orderService.byId(orderId).orElse(null);
		if (order == null || !OPEN.contains(order.status())) {
			return Optional.empty();
		}
		PaymentGateway gateway = gateways.get(order.gateway());
		if (gateway == null) {
			return Optional.empty();
		}
		Optional<GatewayNotification> result = gateway.query(orderId);
		if (result.isEmpty() || !isFinal(result.get())) {
			return Optional.empty();
		}
		return Optional.of(confirmationService.confirm(gateway.code(), result.get()));
	}

	/**
	 * Ordenes de pasarelas reales cuyo enlace ya vencio: antes de vencerlas se
	 * le pregunta a la pasarela, porque la persona pudo pagar al final. Si la
	 * pasarela no responde, la orden sigue pendiente hasta la proxima vuelta:
	 * nunca se vence un pago que quiza se cobro.
	 *
	 * @return cuantas ordenes se vencieron
	 */
	public int expireDueExternal() {
		int expired = 0;
		for (UUID id : orderService.dueExternalOrders(50)) {
			Order order = orderService.byId(id).orElse(null);
			PaymentGateway gateway = order == null ? null : gateways.get(order.gateway());
			if (gateway == null) {
				continue;
			}
			try {
				Optional<GatewayNotification> result = gateway.query(id);
				if (result.isPresent() && isFinal(result.get())) {
					confirmationService.confirm(gateway.code(), result.get());
				}
				else if (result.isEmpty() || !"PENDING".equals(result.get().status())) {
					// Sin pagos en la pasarela: se vence.
					if (orderService.expireOne(id)) {
						expired++;
					}
				}
				// Si la pasarela dice PENDING (por ejemplo, un pago en efectivo en
				// proceso), se deja pendiente y se vuelve a preguntar despues.
			}
			catch (GatewayUnavailableException ex) {
				log.warn("No se pudo consultar la pasarela para la orden {}; se reintentara", id);
			}
		}
		return expired;
	}

	private static boolean isFinal(GatewayNotification n) {
		return "APPROVED".equals(n.status()) || "DECLINED".equals(n.status());
	}

}
