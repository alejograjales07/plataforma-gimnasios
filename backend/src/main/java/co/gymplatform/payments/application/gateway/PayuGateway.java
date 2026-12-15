package co.gymplatform.payments.application.gateway;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * PayU Latam con WebCheckout (Diseno 10, seccion 5). Firma del formulario
 * con MD5 por defecto (gym.payments.payu.signature-algorithm=SHA256 para la otra).
 *
 * - Nuestra pagina muestra un boton que envia el formulario firmado a la
 *   pagina de pago de PayU; la tarjeta solo se escribe alli.
 * - Al volver, el backend PREGUNTA a PayU el estado (query): no confia en los
 *   datos que trae el navegador.
 * - La pagina de confirmacion de PayU (parse) queda lista para cuando el
 *   backend tenga una direccion publica; en localhost PayU no la puede llamar.
 *
 * Se habilita cuando hay credenciales (gym.payments.payu.*). En desarrollo se
 * usan las credenciales publicas del sandbox de PayU: sin registro ni costo.
 */
@Component
public class PayuGateway implements PaymentGateway {

	public static final String CODE = "PAYU";

	static final String SANDBOX_CHECKOUT = "https://sandbox.checkout.payulatam.com/ppp-web-gateway-payu/";
	static final String PRODUCTION_CHECKOUT = "https://checkout.payulatam.com/ppp-web-gateway-payu/";

	private final String merchantId;
	private final String accountId;
	private final String apiKey;
	private final boolean sandbox;
	private final String algorithm;
	private final String publicBaseUrl;
	private final PayuApi api;

	public PayuGateway(@Value("${gym.payments.payu.merchant-id:}") String merchantId,
			@Value("${gym.payments.payu.account-id:}") String accountId,
			@Value("${gym.payments.payu.api-key:}") String apiKey,
			@Value("${gym.payments.payu.sandbox:true}") boolean sandbox,
			@Value("${gym.payments.payu.signature-algorithm:MD5}") String algorithm,
			@Value("${gym.payments.public-base-url:http://localhost:8081}") String publicBaseUrl, PayuApi api) {
		this.merchantId = merchantId == null ? "" : merchantId.trim();
		this.accountId = accountId == null ? "" : accountId.trim();
		this.apiKey = apiKey == null ? "" : apiKey.trim();
		this.sandbox = sandbox;
		// MD5 por defecto: es el algoritmo de los ejemplos de PayU (con SHA256 el
		// sandbox respondio "Invalid Sign" el 2026-12-14).
		this.algorithm = "SHA256".equalsIgnoreCase(algorithm == null ? "" : algorithm.trim()) ? "SHA256" : "MD5";
		this.publicBaseUrl = publicBaseUrl.endsWith("/") ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1)
				: publicBaseUrl;
		this.api = api;
	}

	@Override
	public String code() {
		return CODE;
	}

	@Override
	public boolean enabled() {
		return !merchantId.isEmpty() && !accountId.isEmpty() && !apiKey.isEmpty();
	}

	@Override
	public String checkoutPage(CheckoutOrder order, String checkoutToken) {
		String reference = order.orderId().toString();
		String amount = Long.toString(order.amountCop());
		String description = "Membresía " + order.planName()
				+ (order.branchName() == null ? "" : " (" + order.branchName() + ")");
		StringBuilder fields = new StringBuilder();
		field(fields, "merchantId", merchantId);
		field(fields, "accountId", accountId);
		field(fields, "description", description.length() > 250 ? description.substring(0, 250) : description);
		field(fields, "referenceCode", reference);
		field(fields, "amount", amount);
		field(fields, "tax", "0");
		field(fields, "taxReturnBase", "0");
		field(fields, "currency", order.currency());
		field(fields, "algorithmSignature", algorithm);
		field(fields, "signature",
				PayuSignatures.formSignature(algorithm, apiKey, merchantId, reference, amount, order.currency()));
		field(fields, "test", sandbox ? "1" : "0");
		field(fields, "lng", "es");
		Payer payer = order.payer();
		if (payer != null) {
			field(fields, "buyerEmail", payer.email());
			field(fields, "buyerFullName", payer.fullName());
			if (payer.phone() != null) {
				field(fields, "telephone", payer.phone());
			}
		}
		field(fields, "responseUrl", publicBaseUrl + "/pay/" + reference + "/return");
		field(fields, "confirmationUrl", publicBaseUrl + "/api/v1/payments/webhooks/payu");
		String notice = sandbox
				? "<p class=\"aviso\">PayU en <strong>modo de pruebas</strong>: no se cobra dinero real.</p>\n"
				: "";
		return CheckoutPages.page("Pagar con PayU", notice + """
				<p>%s · %s</p>
				<p class="valor">$ %s %s</p>
				<p>Vas a ir a la página segura de PayU para escribir los datos de tu tarjeta.</p>
				<form method="post" action="%s">
				%s  <button class="aprobar">Ir a pagar con PayU</button>
				</form>
				""".formatted(CheckoutPages.escape(order.planName()), CheckoutPages.escape(order.branchName()),
				CheckoutPages.money(order.amountCop()), CheckoutPages.escape(order.currency()),
				sandbox ? SANDBOX_CHECKOUT : PRODUCTION_CHECKOUT, fields));
	}

	/**
	 * Pagina de confirmacion de PayU (POST x-www-form-urlencoded). Valida el
	 * comercio y la firma (MD5 o SHA256, segun el algoritmo de la cuenta).
	 */
	@Override
	public GatewayNotification parse(String rawBody, Map<String, String> headers, Map<String, String> params) {
		String merchant = params.get("merchant_id");
		String reference = params.get("reference_sale");
		String value = params.get("value");
		String currency = params.get("currency");
		String statePol = params.get("state_pol");
		String sign = params.get("sign");
		if (merchant == null || reference == null || value == null || currency == null || statePol == null
				|| sign == null) {
			throw new InvalidNotificationException("MALFORMED");
		}
		if (!merchantId.equals(merchant.trim())) {
			throw new InvalidNotificationException("INVALID_SIGNATURE");
		}
		String payload;
		try {
			payload = PayuSignatures.confirmationPayload(apiKey, merchant.trim(), reference, value, currency,
					statePol);
		}
		catch (NumberFormatException ex) {
			throw new InvalidNotificationException("MALFORMED");
		}
		boolean valid = PayuSignatures.same(PayuSignatures.md5(payload), sign)
				| PayuSignatures.same(PayuSignatures.sha256(payload), sign);
		if (!valid) {
			throw new InvalidNotificationException("INVALID_SIGNATURE");
		}
		try {
			String status = switch (statePol.trim()) {
				case "4" -> "APPROVED";
				case "5", "6", "104" -> "DECLINED";
				default -> "PENDING";
			};
			return new GatewayNotification(UUID.fromString(reference.trim()), params.get("transaction_id"), status,
					PayuSignatures.wholePesos(new BigDecimal(value.trim())), currency.trim());
		}
		catch (IllegalArgumentException | ArithmeticException ex) {
			throw new InvalidNotificationException("MALFORMED");
		}
	}

	@Override
	public Optional<GatewayNotification> query(UUID orderId) {
		if (!enabled()) {
			return Optional.empty();
		}
		return api.findByReference(orderId);
	}

	private static void field(StringBuilder out, String name, String value) {
		out.append("  <input type=\"hidden\" name=\"").append(name).append("\" value=\"")
				.append(CheckoutPages.escape(value)).append("\">\n");
	}

}
