package co.gymplatform.payments.application.gateway;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pasarela de pruebas servida por el propio backend (Diseno 10, seccion 5).
 * Su pagina tiene dos botones, "Aprobar" y "Rechazar", y su confirmacion va
 * firmada con HMAC-SHA256 igual que una real: se prueba el flujo completo
 * sin internet y sin costo.
 *
 * Solo funciona con gym.payments.simulated.enabled=true (perfil local y
 * pruebas). Si no se configura un secreto, se genera uno al arrancar: la
 * misma aplicacion firma y verifica, asi que no hace falta guardarlo.
 */
@Component
public class SimulatedGateway implements PaymentGateway {

	public static final String CODE = "SIMULATED";
	public static final String SIGNATURE_HEADER = "x-simulated-signature";

	private final boolean enabled;
	private final byte[] secret;
	private final JsonMapper jsonMapper;

	public SimulatedGateway(@Value("${gym.payments.simulated.enabled:false}") boolean enabled,
			@Value("${gym.payments.simulated.secret:}") String configuredSecret, JsonMapper jsonMapper) {
		this.enabled = enabled;
		this.jsonMapper = jsonMapper;
		if (configuredSecret == null || configuredSecret.isBlank()) {
			this.secret = new byte[32];
			new SecureRandom().nextBytes(this.secret);
		}
		else {
			this.secret = configuredSecret.getBytes(StandardCharsets.UTF_8);
		}
	}

	@Override
	public String code() {
		return CODE;
	}

	@Override
	public boolean enabled() {
		return enabled;
	}

	@Override
	public String checkoutPage(CheckoutOrder order, String checkoutToken) {
		String token = CheckoutPages.escape(checkoutToken);
		String action = "/pay/" + order.orderId() + "/simulated";
		return CheckoutPages.page("Pago de prueba", """
				<p class="aviso">Pasarela <strong>simulada</strong>: no se cobra dinero real.</p>
				<p>%s · %s</p>
				<p class="valor">$ %s %s</p>
				<form method="post" action="%s">
				  <input type="hidden" name="t" value="%s">
				  <button name="result" value="APPROVED" class="aprobar">Aprobar pago</button>
				  <button name="result" value="DECLINED" class="rechazar">Rechazar pago</button>
				</form>
				""".formatted(CheckoutPages.escape(order.planName()), CheckoutPages.escape(order.branchName()),
				CheckoutPages.money(order.amountCop()), CheckoutPages.escape(order.currency()), action, token));
	}

	/** Cuerpo JSON de la confirmacion que "envia" esta pasarela. */
	public String notificationBody(UUID orderId, String status, long amountCop, String currency) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("orderId", orderId.toString());
		body.put("transactionId", "SIM-" + UUID.randomUUID());
		body.put("status", status);
		body.put("amountCop", amountCop);
		body.put("currency", currency);
		return jsonMapper.writeValueAsString(body);
	}

	/** Firma HMAC-SHA256 en hexadecimal. */
	public String sign(String rawBody) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secret, "HmacSHA256"));
			return HexFormat.of().formatHex(mac.doFinal(rawBody.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException | InvalidKeyException ex) {
			throw new IllegalStateException("HMAC-SHA256 no disponible", ex);
		}
	}

	@Override
	public GatewayNotification parse(String rawBody, Map<String, String> headers, Map<String, String> params) {
		String received = headers.get(SIGNATURE_HEADER);
		if (rawBody == null || received == null || !MessageDigest.isEqual(sign(rawBody).getBytes(StandardCharsets.UTF_8),
				received.getBytes(StandardCharsets.UTF_8))) {
			throw new InvalidNotificationException("INVALID_SIGNATURE");
		}
		try {
			JsonNode json = jsonMapper.readTree(rawBody);
			return new GatewayNotification(UUID.fromString(json.get("orderId").asString()),
					json.get("transactionId").asString(), json.get("status").asString(),
					json.get("amountCop").asLong(), json.get("currency").asString());
		}
		catch (RuntimeException ex) {
			throw new InvalidNotificationException("MALFORMED");
		}
	}

}
