package co.gymplatform.payments.application.gateway;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

/**
 * Interpreta la respuesta de ORDER_DETAIL_BY_REFERENCE_CODE de PayU:
 * code = SUCCESS y result.payload = lista de ordenes, cada una con sus
 * transacciones (transactionResponse.state y additionalValues.TX_VALUE).
 *
 * Si alguna transaccion quedo aprobada, manda esa (una persona puede
 * reintentar despues de un rechazo). Si no, rechazada si alguna termino mal,
 * o pendiente.
 */
final class PayuReports {

	private PayuReports() {
	}

	static Optional<GatewayNotification> parse(JsonNode root, UUID orderId) {
		if (root == null || !"SUCCESS".equals(text(root.path("code")))) {
			throw new GatewayUnavailableException("PAYU_QUERY_FAILED");
		}
		JsonNode payload = root.path("result").path("payload");
		if (payload.isMissingNode() || payload.isNull() || payload.size() == 0) {
			return Optional.empty();
		}
		GatewayNotification declined = null;
		GatewayNotification pending = null;
		String reference = orderId.toString();
		for (int i = 0; i < payload.size(); i++) {
			JsonNode order = payload.get(i);
			if (!reference.equals(text(order.path("referenceCode")))) {
				continue;
			}
			JsonNode transactions = order.path("transactions");
			for (int j = 0; j < transactions.size(); j++) {
				JsonNode tx = transactions.get(j);
				String state = text(tx.path("transactionResponse").path("state"));
				GatewayNotification n = notification(orderId, tx, state);
				switch (state) {
					case "APPROVED" -> {
						return Optional.of(n);
					}
					case "DECLINED", "EXPIRED", "ERROR" -> declined = n;
					default -> pending = n;
				}
			}
		}
		if (declined != null) {
			return Optional.of(declined);
		}
		return Optional.ofNullable(pending);
	}

	/** Texto de un valor simple; "" si falta, es null o es un objeto o lista. */
	static String text(JsonNode node) {
		if (node == null || node.isMissingNode() || node.isNull() || node.isObject() || node.isArray()) {
			return "";
		}
		return node.asString();
	}

	private static GatewayNotification notification(UUID orderId, JsonNode tx, String state) {
		String status = switch (state) {
			case "APPROVED" -> "APPROVED";
			case "DECLINED", "EXPIRED", "ERROR" -> "DECLINED";
			default -> "PENDING";
		};
		JsonNode value = tx.path("additionalValues").path("TX_VALUE");
		long amount = -1;
		String currency = text(value.path("currency"));
		String raw = text(value.path("value"));
		if (!raw.isBlank()) {
			try {
				amount = PayuSignatures.wholePesos(new BigDecimal(raw));
			}
			catch (NumberFormatException | ArithmeticException ex) {
				amount = -1;
			}
		}
		String transactionId = text(tx.path("id"));
		return new GatewayNotification(orderId, transactionId.isBlank() ? null : transactionId, status, amount,
				currency.isBlank() ? null : currency);
	}

}
