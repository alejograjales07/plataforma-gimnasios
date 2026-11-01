package co.gymplatform.shared.error;

import org.springframework.http.HttpStatus;

/** Se supero un limite de uso (429). */
public class TooManyRequestsException extends ApiException {

	public TooManyRequestsException(String detail) {
		super(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Demasiadas solicitudes", detail);
	}

}
