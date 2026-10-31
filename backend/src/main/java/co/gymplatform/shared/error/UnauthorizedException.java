package co.gymplatform.shared.error;

import org.springframework.http.HttpStatus;

/** Credenciales o tokens no validos (401). */
public class UnauthorizedException extends ApiException {

	public UnauthorizedException(String code, String title, String detail) {
		super(HttpStatus.UNAUTHORIZED, code, title, detail);
	}

}
