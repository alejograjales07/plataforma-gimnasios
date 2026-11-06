package co.gymplatform.memberships.application;

import java.util.UUID;

/**
 * Se publica cuando recepcion ANULA una membresia (Diseno 08, seccion 4).
 * Se entrega dentro de la misma transaccion: si quien lo escucha falla, la
 * anulacion tampoco se guarda. Asi otros modulos (por ejemplo, clases)
 * reaccionan sin que memberships dependa de ellos.
 */
public record MembershipCancelledEvent(UUID membershipId, UUID userId, UUID actorId, String reason) {
}
