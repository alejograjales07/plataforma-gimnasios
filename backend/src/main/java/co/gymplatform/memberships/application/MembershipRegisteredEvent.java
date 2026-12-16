package co.gymplatform.memberships.application;

import java.time.Instant;
import java.util.UUID;

import co.gymplatform.memberships.domain.PaymentMethod;

/**
 * Recepcion registro una membresia pagada en el gimnasio. Se publica DENTRO
 * de la transaccion de la venta: el modulo de pagos la anota en su registro
 * y, si algo falla, se deshace todo junto. No se publica para las cargas
 * manuales de membresias antiguas (ese dinero no entra a la caja de hoy).
 */
public record MembershipRegisteredEvent(UUID membershipId, UUID userId, UUID branchId, long amountCop,
		PaymentMethod method, String reference, UUID receivedBy, Instant paidAt) {
}
