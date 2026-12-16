package co.gymplatform.payments.application.gateway;

/** Confirmacion con firma invalida o mal formada: no se procesa. */
public class InvalidNotificationException extends RuntimeException {

	public InvalidNotificationException(String reason) {
		super(reason);
	}

}
