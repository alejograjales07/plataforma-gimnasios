package co.gymplatform.payments.application;

import java.sql.Timestamp;
import java.time.Clock;

import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.memberships.application.MembershipCancelledEvent;
import co.gymplatform.memberships.application.MembershipRegisteredEvent;

/**
 * Anota los pagos del gimnasio en el registro unico (Diseno 10, seccion 3).
 * Escucha los eventos de las ventas DENTRO de su transaccion (MANDATORY):
 * si la venta falla, el pago tampoco queda. Asi el modulo de membresias no
 * depende del de pagos.
 */
@Component
public class PaymentRecorder {

	private final JdbcTemplate jdbc;
	private final Clock clock;

	public PaymentRecorder(JdbcTemplate jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	@EventListener
	@Transactional(propagation = Propagation.MANDATORY)
	public void onMembershipRegistered(MembershipRegisteredEvent event) {
		jdbc.update("""
				INSERT INTO payments (membership_id, user_id, branch_id, channel, method, amount_cop, reference,
				                      received_by, paid_at)
				VALUES (?, ?, ?, 'DESK', ?, ?, ?, ?, ?)""", event.membershipId(), event.userId(), event.branchId(),
				event.method().name(), event.amountCop(), event.reference(), event.receivedBy(),
				Timestamp.from(event.paidAt()));
	}

	/** Anular la membresia reversa su pago (si tenia uno). El pago nunca se borra. */
	@EventListener
	@Transactional(propagation = Propagation.MANDATORY)
	public void onMembershipCancelled(MembershipCancelledEvent event) {
		jdbc.update("""
				UPDATE payments SET status = 'REVERSED', reversed_at = ?, reversed_by = ?, reversal_reason = ?
				WHERE membership_id = ? AND status = 'COMPLETED'""", Timestamp.from(clock.instant()), event.actorId(),
				event.reason(), event.membershipId());
	}

}
