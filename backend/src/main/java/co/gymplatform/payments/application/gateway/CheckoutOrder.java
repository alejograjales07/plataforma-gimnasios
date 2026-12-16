package co.gymplatform.payments.application.gateway;

import java.util.UUID;

/** Lo que una pasarela necesita para mostrar el pago. Sin datos personales. */
public record CheckoutOrder(UUID orderId, String planName, long amountCop, String currency, String branchName,
		Payer payer) {
}
