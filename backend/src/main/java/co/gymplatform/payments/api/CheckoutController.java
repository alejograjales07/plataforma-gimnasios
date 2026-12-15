package co.gymplatform.payments.api;

import java.util.Map;
import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import co.gymplatform.payments.application.PaymentOrderService;
import co.gymplatform.payments.application.PaymentOrderService.Order;
import co.gymplatform.payments.application.PaymentStatusService;
import co.gymplatform.payments.application.PaymentWebhookService;
import co.gymplatform.payments.application.gateway.GatewayUnavailableException;
import co.gymplatform.payments.application.gateway.CheckoutPages;
import co.gymplatform.payments.application.gateway.SimulatedGateway;

/**
 * Paginas de pago que abre el navegador del miembro (sin sesion de la app:
 * las protege el token aleatorio del enlace).
 */
@Controller
public class CheckoutController {

	private static final String HTML = MediaType.TEXT_HTML_VALUE + ";charset=UTF-8";

	private final PaymentOrderService orderService;
	private final PaymentWebhookService webhookService;
	private final SimulatedGateway simulatedGateway;
	private final PaymentStatusService statusService;

	public CheckoutController(PaymentOrderService orderService, PaymentWebhookService webhookService,
			SimulatedGateway simulatedGateway, PaymentStatusService statusService) {
		this.orderService = orderService;
		this.webhookService = webhookService;
		this.simulatedGateway = simulatedGateway;
		this.statusService = statusService;
	}

	/**
	 * Pagina a la que vuelve la persona desde la pasarela (responseUrl). No se
	 * confia en los datos que trae el navegador: se le pregunta a la pasarela.
	 * Solo muestra un mensaje general, sin datos de la persona ni montos.
	 */
	@GetMapping(value = "/pay/{orderId}/return", produces = HTML)
	@ResponseBody
	public String returnFromGateway(@PathVariable UUID orderId) {
		boolean checked = true;
		try {
			statusService.refresh(orderId);
		}
		catch (GatewayUnavailableException ex) {
			checked = false;
		}
		Order order = orderService.byId(orderId).orElse(null);
		if (order == null) {
			return CheckoutPages.message("Pago no encontrado", "Vuelve a la app para ver el estado de tu pago.");
		}
		return switch (order.status()) {
			case "APPROVED" -> CheckoutPages.message("Pago aprobado",
					"Tu membresía ya está activa. Puedes volver a la app.");
			case "DECLINED" -> CheckoutPages.message("Pago rechazado",
					"No se hizo ningún cobro. Puedes intentarlo de nuevo desde la app o pagar en recepción.");
			case "ERROR" -> CheckoutPages.message("Estamos revisando tu pago",
					"El gimnasio lo revisará. Si se hizo algún cobro, acércate a recepción con el comprobante.");
			default -> CheckoutPages.message("Tu pago está en proceso", checked
					? "Todavía no tenemos la confirmación de la pasarela. En la app puedes consultar el estado en unos minutos."
					: "No pudimos consultar la pasarela en este momento. En la app puedes consultar el estado en unos minutos.");
		};
	}

	@GetMapping(value = "/pay/{orderId}", produces = HTML)
	@ResponseBody
	public String checkout(@PathVariable UUID orderId, @RequestParam(name = "t", required = false) String token) {
		return orderService.checkoutPage(orderId, token);
	}

	/**
	 * Botones de la pasarela simulada: arma la confirmacion firmada y la
	 * procesa por el MISMO camino que una confirmacion real.
	 */
	@PostMapping(value = "/pay/{orderId}/simulated", produces = HTML)
	@ResponseBody
	public String simulatedResult(@PathVariable UUID orderId, @RequestParam(name = "t", required = false) String token,
			@RequestParam(name = "result", required = false) String result) {
		Order order = orderService.byToken(orderId, token);
		if (!simulatedGateway.enabled() || order == null || !SimulatedGateway.CODE.equals(order.gateway())) {
			return CheckoutPages.message("Pago no encontrado", "Este enlace de pago no existe o ya no es válido.");
		}
		if (!"APPROVED".equals(result) && !"DECLINED".equals(result)) {
			return CheckoutPages.message("Opción no válida", "Vuelve a abrir el enlace de pago.");
		}
		if (!"PENDING".equals(order.status())) {
			return CheckoutPages.message("Pago no disponible",
					"Este pago ya se procesó o venció. Vuelve a la app para ver su estado.");
		}
		String body = simulatedGateway.notificationBody(orderId, result, order.amountCop(), order.currency());
		String outcome = webhookService.receive(SimulatedGateway.CODE, body,
				Map.of(SimulatedGateway.SIGNATURE_HEADER, simulatedGateway.sign(body)), Map.of());
		return switch (outcome) {
			case "APPROVED" -> CheckoutPages.message("Pago aprobado",
					"Tu membresía ya está activa. Puedes volver a la app.");
			case "DECLINED" -> CheckoutPages.message("Pago rechazado",
					"No se hizo ningún cobro. Puedes intentarlo de nuevo desde la app.");
			default -> CheckoutPages.message("Pago no procesado", "Vuelve a la app para ver el estado de tu pago.");
		};
	}

}
