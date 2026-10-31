package co.gymplatform.shared.error;

import org.springframework.http.HttpStatus;

/** La operacion choca con el estado actual de los datos (409). */
public class ConflictException extends ApiException {

	public ConflictException(String code, String title, String detail) {
		super(HttpStatus.CONFLICT, code, title, detail);
	}

}
