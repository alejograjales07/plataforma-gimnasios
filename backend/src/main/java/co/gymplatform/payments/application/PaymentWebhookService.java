package co.gymplatform.payments.application;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import co.gymplatform.payments.application.gateway.GatewayNotification;
import co.gymplatform.payments.application.gateway.InvalidNotificationException;
import co.gymplatform.payments.application.gateway.PaymentGateway;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ResourceNotFoundException;

/**
 * Recibe las confirmaciones de las pasarelas: primero valida la firma con el
 * adaptador de esa pasarela y solo entonces procesa. Una firma invalida
 * responde 400 y queda anotada; nunca cambia una orden.
 */
@Service
public class PaymentWebhookService {

	private final Map<String, PaymentGateway> gateways;
	private final PaymentConfirmationService confirmationService;

	public PaymentWebhookService(List<PaymentGateway> gateways, PaymentConfirmationService confirmationService) {
		this.gateways = gateways.stream().collect(Collectors.toMap(PaymentGateway::code, Function.identity()));
		this.confirmationService = confirmationService;
	}

	public String receive(String gatewayCode, String rawBody, Map<String, String> headers,
			Map<String, String> params) {
		PaymentGateway gateway = gateways.get(gatewayCode.toUpperCase());
		if (gateway == null || !gateway.enabled()) {
			throw new ResourceNotFoundException("GATEWAY_NOT_FOUND", "Pasarela no encontrada",
					"El recurso solicitado no existe.");
		}
		GatewayNotification notification;
		try {
			notification = gateway.parse(rawBody, headers, params);
		}
		catch (InvalidNotificationException ex) {
			confirmationService.rejected(gateway.code(), ex.getMessage());
			throw new BusinessRuleException("INVALID_NOTIFICATION", "Confirmación no válida",
					"La confirmación no tiene una firma válida.");
		}
		return confirmationService.confirm(gateway.code(), notification);
	}

}
