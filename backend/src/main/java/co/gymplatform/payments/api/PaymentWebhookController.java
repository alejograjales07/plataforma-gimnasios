package co.gymplatform.payments.api;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.payments.application.PaymentWebhookService;

/**
 * Confirmaciones que envian las pasarelas (servidor a servidor). Es publico,
 * pero cada confirmacion se valida por su firma antes de tocar una orden.
 */
@RestController
public class PaymentWebhookController {

	private final PaymentWebhookService webhookService;

	public PaymentWebhookController(PaymentWebhookService webhookService) {
		this.webhookService = webhookService;
	}

	@PostMapping("/api/v1/payments/webhooks/{gateway}")
	public Map<String, Boolean> receive(@PathVariable String gateway, @RequestBody(required = false) String body,
			HttpServletRequest request) {
		Map<String, String> headers = new HashMap<>();
		for (String name : Collections.list(request.getHeaderNames())) {
			headers.put(name.toLowerCase(), request.getHeader(name));
		}
		Map<String, String> params = new HashMap<>();
		request.getParameterMap().forEach((k, v) -> params.put(k, v.length == 0 ? null : v[0]));
		webhookService.receive(gateway, body, headers, params);
		return Map.of("received", true);
	}

}
