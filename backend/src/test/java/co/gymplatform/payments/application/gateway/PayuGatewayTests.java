package co.gymplatform.payments.application.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.json.JsonMapper;

/** Firmas y formatos de PayU, sin red ni Spring (Tarea 11.6). */
class PayuGatewayTests {

	private static final String KEY = "clave-de-prueba";
	private static final UUID ORDER = UUID.fromString("01a27800-0000-7000-8000-000000000001");

	private final PayuGateway gateway = new PayuGateway("508029", "512321", KEY, true, "MD5",
			"http://localhost:8081/", id -> Optional.empty());

	private final JsonMapper json = JsonMapper.builder().build();

	// ---------------------------------------------------------------- firmas

	@Test
	void laFirmaDeConfirmacionCoincideConElEjemploOficialDePayu() {
		// Ejemplo de la documentacion de PayU: valor 150.00 se firma como 150.0.
		String payload = PayuSignatures.confirmationPayload("4Vj8eK4rloUd272L48hsrarnUA", "508029", "TestPayU04",
				"150.00", "USD", "4");
		assertThat(payload).isEqualTo("4Vj8eK4rloUd272L48hsrarnUA~508029~TestPayU04~150.0~USD~4");
		assertThat(PayuSignatures.md5(payload)).isEqualTo("b607a2c2fa100e0947b206d41864fb86");
	}

	@Test
	void elValorDeLaFirmaUsaUnoODosDecimalesComoPideElManual() {
		assertThat(PayuSignatures.newValue("150.00")).isEqualTo("150.0");
		assertThat(PayuSignatures.newValue("150.26")).isEqualTo("150.26");
		assertThat(PayuSignatures.newValue("150.20")).isEqualTo("150.2");
		assertThat(PayuSignatures.newValue("90000")).isEqualTo("90000.0");
	}

	// ---------------------------------------------------------------- pagina de pago

	@Test
	void laPaginaDePagoEnviaElFormularioFirmadoAlSandbox() {
		CheckoutOrder order = new CheckoutOrder(ORDER, "Mensual <b>", 90000, "COP", "Sede Norte",
				new Payer("ana@ejemplo.com", "Ana Prueba", null));

		String html = gateway.checkoutPage(order, "token");

		String signature = PayuSignatures.md5(KEY + "~508029~" + ORDER + "~90000~COP");
		assertThat(html).contains("action=\"" + PayuGateway.SANDBOX_CHECKOUT + "\"")
				.contains("name=\"signature\" value=\"" + signature + "\"")
				.contains("name=\"algorithmSignature\" value=\"MD5\"")
				.contains("name=\"referenceCode\" value=\"" + ORDER + "\"")
				.contains("name=\"amount\" value=\"90000\"")
				.contains("name=\"test\" value=\"1\"")
				.contains("name=\"buyerEmail\" value=\"ana@ejemplo.com\"")
				.contains("name=\"responseUrl\" value=\"http://localhost:8081/pay/" + ORDER + "/return\"")
				.contains("Ir a pagar con PayU")
				.doesNotContain("name=\"telephone\"")
				.doesNotContain("<b>")
				.doesNotContain(KEY);
	}

	@Test
	void laFirmaDelFormularioCoincideConElEjemploOficialDePayu() {
		// Ejemplo del manual de WebCheckout: referencia TestPayU, 20000 COP.
		assertThat(PayuSignatures.formSignature("MD5", "4Vj8eK4rloUd272L48hsrarnUA", "508029", "TestPayU", "20000",
				"COP")).isEqualTo(PayuSignatures.md5("4Vj8eK4rloUd272L48hsrarnUA~508029~TestPayU~20000~COP"));
		assertThat(PayuSignatures.formSignature("SHA256", "k", "1", "r", "2", "COP"))
				.isEqualTo(PayuSignatures.sha256("k~1~r~2~COP"));
	}

	@Test
	void sinCredencialesPayuQuedaDeshabilitado() {
		PayuGateway empty = new PayuGateway("", "", "", true, "MD5", "http://localhost:8081", id -> Optional.empty());
		assertThat(empty.enabled()).isFalse();
		assertThat(gateway.enabled()).isTrue();
	}

	// ---------------------------------------------------------------- confirmacion

	private Map<String, String> confirmation(String value, String state, String algorithm) {
		Map<String, String> params = new HashMap<>();
		params.put("merchant_id", "508029");
		params.put("reference_sale", ORDER.toString());
		params.put("value", value);
		params.put("currency", "COP");
		params.put("state_pol", state);
		params.put("transaction_id", "tx-1");
		String payload = PayuSignatures.confirmationPayload(KEY, "508029", ORDER.toString(), value, "COP", state);
		params.put("sign", "MD5".equals(algorithm) ? PayuSignatures.md5(payload) : PayuSignatures.sha256(payload));
		return params;
	}

	@Test
	void unaConfirmacionBienFirmadaSeInterpreta() {
		GatewayNotification approved = gateway.parse("", Map.of(), confirmation("90000.00", "4", "MD5"));
		assertThat(approved.orderId()).isEqualTo(ORDER);
		assertThat(approved.status()).isEqualTo("APPROVED");
		assertThat(approved.amountCop()).isEqualTo(90000);
		assertThat(approved.transactionId()).isEqualTo("tx-1");

		assertThat(gateway.parse("", Map.of(), confirmation("90000.00", "6", "SHA256")).status())
				.isEqualTo("DECLINED");
		assertThat(gateway.parse("", Map.of(), confirmation("90000.00", "7", "MD5")).status()).isEqualTo("PENDING");
	}

	@Test
	void unaConfirmacionAlteradaODeOtroComercioSeRechaza() {
		Map<String, String> tampered = confirmation("90000.00", "4", "MD5");
		tampered.put("value", "1000.00");
		assertThatThrownBy(() -> gateway.parse("", Map.of(), tampered)).isInstanceOf(InvalidNotificationException.class)
				.hasMessage("INVALID_SIGNATURE");

		Map<String, String> otherMerchant = confirmation("90000.00", "4", "MD5");
		otherMerchant.put("merchant_id", "999999");
		assertThatThrownBy(() -> gateway.parse("", Map.of(), otherMerchant))
				.isInstanceOf(InvalidNotificationException.class);

		Map<String, String> incomplete = confirmation("90000.00", "4", "MD5");
		incomplete.remove("sign");
		assertThatThrownBy(() -> gateway.parse("", Map.of(), incomplete)).hasMessage("MALFORMED");
	}

	// ---------------------------------------------------------------- consultas

	private String reportWith(String... states) {
		StringBuilder txs = new StringBuilder();
		for (int i = 0; i < states.length; i++) {
			if (i > 0) {
				txs.append(',');
			}
			txs.append("""
					{"id":"tx-%d","transactionResponse":{"state":"%s"},
					 "additionalValues":{"TX_VALUE":{"value":90000.00,"currency":"COP"}}}""".formatted(i, states[i]));
		}
		return """
				{"code":"SUCCESS","error":null,"result":{"payload":[
				  {"id":857817550,"referenceCode":"%s","status":"CAPTURED","transactions":[%s]}]}}"""
				.formatted(ORDER, txs);
	}

	@Test
	void laConsultaDevuelveElPagoAprobadoAunqueHayaUnRechazoAntes() {
		Optional<GatewayNotification> result = PayuReports.parse(json.readTree(reportWith("DECLINED", "APPROVED")),
				ORDER);
		assertThat(result).isPresent();
		assertThat(result.get().status()).isEqualTo("APPROVED");
		assertThat(result.get().transactionId()).isEqualTo("tx-1");
		assertThat(result.get().amountCop()).isEqualTo(90000);
		assertThat(result.get().currency()).isEqualTo("COP");
	}

	@Test
	void laConsultaDistingueRechazadoPendienteYSinPagos() {
		assertThat(PayuReports.parse(json.readTree(reportWith("DECLINED")), ORDER).get().status())
				.isEqualTo("DECLINED");
		assertThat(PayuReports.parse(json.readTree(reportWith("PENDING")), ORDER).get().status())
				.isEqualTo("PENDING");
		assertThat(PayuReports.parse(json.readTree("""
				{"code":"SUCCESS","error":null,"result":{"payload":null}}"""), ORDER)).isEmpty();
		assertThatThrownBy(() -> PayuReports.parse(json.readTree("""
				{"code":"ERROR","error":"Invalid credentials","result":null}"""), ORDER))
				.isInstanceOf(GatewayUnavailableException.class);
	}

}
