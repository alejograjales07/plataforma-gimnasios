package co.gymplatform.shared.error;

import org.springframework.http.HttpStatus;

/** La persona esta identificada, pero no puede hacer esto (403). */
public class ForbiddenException extends ApiException {

	public ForbiddenException(String code, String title, String detail) {
		super(HttpStatus.FORBIDDEN, code, title, detail);
	}

}
