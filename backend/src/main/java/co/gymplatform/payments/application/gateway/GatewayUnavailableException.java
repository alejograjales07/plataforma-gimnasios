package co.gymplatform.payments.application.gateway;

/** No se pudo hablar con la pasarela (caida, sin internet, respuesta inesperada). */
public class GatewayUnavailableException extends RuntimeException {

	public GatewayUnavailableException(String reason) {
		super(reason);
	}

	public GatewayUnavailableException(String reason, Throwable cause) {
		super(reason, cause);
	}

}
