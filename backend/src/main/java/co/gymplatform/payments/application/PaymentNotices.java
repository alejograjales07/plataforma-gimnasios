package co.gymplatform.payments.application;

import java.util.Map;

import co.gymplatform.notifications.application.Notice;
import co.gymplatform.notifications.domain.NotificationCategory;
import co.gymplatform.payments.application.PaymentOrderService.Order;

/**
 * Avisos de los pagos en linea (Diseno 10, seccion 4). Como los de
 * membresias: el plan, nunca el monto ni referencias de la pasarela. El pago
 * aprobado no tiene aviso propio: lo cubre "Tu membresia quedo registrada".
 */
final class PaymentNotices {

	private PaymentNotices() {
	}

	static Notice declined(Order order) {
		return Notice.of(order.userId(), NotificationCategory.MEMBERSHIP, "PAYMENT_DECLINED",
				"Tu pago no fue aprobado",
				"El pago del plan " + order.planName() + " no fue aprobado y no se hizo ningún cobro. "
						+ "Puedes intentarlo de nuevo desde la app o pagar en recepción.",
				Map.of("orderId", order.id()))
				.withDedupKey("PAYMENT_DECLINED:" + order.id());
	}

	/** La pasarela confirmo algo que no coincide con la orden: lo revisa el gimnasio. */
	static Notice review(Order order) {
		return Notice.of(order.userId(), NotificationCategory.MEMBERSHIP, "PAYMENT_REVIEW",
				"Estamos revisando tu pago",
				"No pudimos confirmar automáticamente tu pago del plan " + order.planName()
						+ ". El gimnasio lo revisará; si se hizo algún cobro, acércate a recepción con el comprobante.",
				Map.of("orderId", order.id()))
				.withDedupKey("PAYMENT_REVIEW:" + order.id());
	}

}
