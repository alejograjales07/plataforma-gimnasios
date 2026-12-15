package co.gymplatform.payments.application.gateway;

import java.util.Optional;
import java.util.UUID;

/**
 * Consultas de PayU (API de reportes). Es una interfaz para que las pruebas
 * automaticas no dependan de internet ni del sandbox de PayU.
 */
public interface PayuApi {

	/**
	 * Estado del pago de una orden, buscada por nuestra referencia (el id de la orden).
	 *
	 * @return vacio si PayU aun no tiene transacciones para esa referencia
	 * @throws GatewayUnavailableException si PayU no respondio bien
	 */
	Optional<GatewayNotification> findByReference(UUID orderId);

}
