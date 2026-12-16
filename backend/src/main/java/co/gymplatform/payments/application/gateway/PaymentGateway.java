package co.gymplatform.payments.application.gateway;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Una pasarela de pagos intercambiable (Diseno 10, seccion 5). Agregar otra
 * (por ejemplo, la que elija el gimnasio para produccion) solo requiere una
 * implementacion nueva; las ordenes y la activacion no cambian.
 */
public interface PaymentGateway {

	/** SIMULATED, PAYU... Igual al valor guardado en payment_orders.gateway. */
	String code();

	/** Si esta instalacion la puede usar ahora (configurada y encendida). */
	boolean enabled();

	/**
	 * HTML de la pagina de pago que abre el navegador del miembro. La tarjeta
	 * se escribe en la pagina de la pasarela, nunca en la nuestra.
	 */
	String checkoutPage(CheckoutOrder order, String checkoutToken);

	/**
	 * Valida la firma de una confirmacion y la interpreta.
	 *
	 * @throws InvalidNotificationException si la firma o el formato no son validos
	 */
	GatewayNotification parse(String rawBody, Map<String, String> headers, Map<String, String> params);

	/**
	 * Pregunta a la pasarela el estado de una orden (servidor a servidor). Sirve
	 * cuando la pasarela no puede avisarnos (localhost) o el aviso se perdio.
	 *
	 * @return vacio si la pasarela no tiene pagos para esa orden o no permite consultar
	 * @throws GatewayUnavailableException si no se pudo consultar
	 */
	default Optional<GatewayNotification> query(UUID orderId) {
		return Optional.empty();
	}

}
