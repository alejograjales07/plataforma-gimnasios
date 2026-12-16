package co.gymplatform.payments.application.gateway;

import java.util.UUID;

/**
 * Confirmacion ya validada de una pasarela.
 *
 * @param status APPROVED, DECLINED o PENDING
 */
public record GatewayNotification(UUID orderId, String transactionId, String status, long amountCop,
		String currency) {
}
