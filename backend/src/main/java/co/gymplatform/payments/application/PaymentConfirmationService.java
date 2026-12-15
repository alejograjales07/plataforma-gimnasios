package co.gymplatform.payments.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.memberships.application.MembershipSalesService;
import co.gymplatform.notifications.application.Notifier;
import co.gymplatform.memberships.application.MembershipView;
import co.gymplatform.payments.application.PaymentOrderService.Order;
import co.gymplatform.payments.application.gateway.GatewayNotification;

/**
 * Procesa una confirmacion YA VALIDADA de la pasarela (Diseno 10, seccion 4).
 *
 * - Bloquea la orden (FOR UPDATE): dos confirmaciones simultaneas no crean
 *   dos membresias.
 * - Exige el mismo monto y moneda de la orden.
 * - Una orden aprobada no se procesa otra vez (confirmacion repetida).
 * - Un pago aprobado se respeta aunque la orden ya hubiera vencido o se
 *   hubiera cancelado en la app: el dinero ya se recibio.
 * - Cada confirmacion queda en payment_notifications con lo que se hizo.
 */
@Service
public class PaymentConfirmationService {

	private static final Logger log = LoggerFactory.getLogger(PaymentConfirmationService.class);

	private final JdbcTemplate jdbc;
	private final MembershipSalesService salesService;
	private final Notifier notifier;
	private final Clock clock;

	public PaymentConfirmationService(JdbcTemplate jdbc, MembershipSalesService salesService, Notifier notifier,
			Clock clock) {
		this.jdbc = jdbc;
		this.salesService = salesService;
		this.notifier = notifier;
		this.clock = clock;
	}

	/** @return lo que se hizo: APPROVED, DECLINED, DUPLICATE, AMOUNT_MISMATCH, UNKNOWN_ORDER, IGNORED. */
	@Transactional
	public String confirm(String gateway, GatewayNotification n) {
		List<Order> found = jdbc.query("SELECT " + PaymentOrderService.COLUMNS
				+ " FROM payment_orders WHERE id = ? AND gateway = ? FOR UPDATE", PaymentOrderService.ROW, n.orderId(),
				gateway);
		if (found.isEmpty()) {
			return record(null, gateway, n, true, "UNKNOWN_ORDER");
		}
		Order order = found.get(0);
		Timestamp now = Timestamp.from(clock.instant());
		if ("APPROVED".equals(order.status())) {
			return record(order.id(), gateway, n, true, "DUPLICATE");
		}
		if (n.amountCop() != order.amountCop() || !order.currency().equals(n.currency())) {
			// Nunca se activa por un monto distinto al fijado por el servidor.
			log.warn("Confirmacion con monto distinto para la orden {}", order.id());
			jdbc.update("""
					UPDATE payment_orders SET status = 'ERROR', failure_reason = 'AMOUNT_MISMATCH', completed_at = ?
					WHERE id = ?""", now, order.id());
			notifier.notify(PaymentNotices.review(order));
			return record(order.id(), gateway, n, true, "AMOUNT_MISMATCH");
		}
		switch (n.status()) {
			case "APPROVED" -> {
				MembershipView membership = salesService.registerOnline(order.userId(), order.planId(),
						order.branchId(), n.transactionId());
				jdbc.update("""
						INSERT INTO payments (membership_id, user_id, branch_id, channel, method, amount_cop, reference,
						                      paid_at)
						VALUES (?, ?, ?, 'ONLINE', 'ONLINE', ?, ?, ?)""", membership.id(), order.userId(),
						order.branchId(), order.amountCop(), n.transactionId(), now);
				jdbc.update("""
						UPDATE payment_orders
						SET status = 'APPROVED', membership_id = ?, gateway_reference = ?, failure_reason = NULL,
						    completed_at = ?
						WHERE id = ?""", membership.id(), n.transactionId(), now, order.id());
				return record(order.id(), gateway, n, true, "APPROVED");
			}
			case "DECLINED" -> {
				if ("PENDING".equals(order.status())) {
					jdbc.update("""
							UPDATE payment_orders SET status = 'DECLINED', gateway_reference = ?, completed_at = ?
							WHERE id = ?""", n.transactionId(), now, order.id());
					notifier.notify(PaymentNotices.declined(order));
					return record(order.id(), gateway, n, true, "DECLINED");
				}
				return record(order.id(), gateway, n, true, "IGNORED");
			}
			default -> {
				return record(order.id(), gateway, n, true, "IGNORED");
			}
		}
	}

	/**
	 * Una confirmacion rechazada por firma o formato: se anota sin confiar en su
	 * contenido. Se llama fuera de toda transaccion, asi que queda guardada
	 * aunque despues se responda 400.
	 */
	@Transactional
	public void rejected(String gateway, String reason) {
		log.warn("Confirmacion de pago rechazada ({}, {})", gateway, reason);
		jdbc.update("""
				INSERT INTO payment_notifications (gateway, signature_valid, outcome, received_at)
				VALUES (?, false, ?, ?)""", gateway, reason, Timestamp.from(clock.instant()));
	}

	private String record(UUID orderId, String gateway, GatewayNotification n, boolean valid, String outcome) {
		jdbc.update("""
				INSERT INTO payment_notifications (order_id, gateway, transaction_id, reported_status, amount_cop,
				                                   currency, signature_valid, outcome, received_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""", orderId, gateway, truncate(n.transactionId()),
				truncate(n.status()), n.amountCop(), n.currency(), valid, outcome, Timestamp.from(clock.instant()));
		return outcome;
	}

	private static String truncate(String value) {
		return value == null || value.length() <= 100 ? value : value.substring(0, 100);
	}

}
