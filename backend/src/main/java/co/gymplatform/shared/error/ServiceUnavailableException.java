package co.gymplatform.shared.error;

import org.springframework.http.HttpStatus;

/** Una funcion que esta instalacion no tiene disponible ahora (503). */
public class ServiceUnavailableException extends ApiException {

	public ServiceUnavailableException(String code, String title, String detail) {
		super(HttpStatus.SERVICE_UNAVAILABLE, code, title, detail);
	}

}
