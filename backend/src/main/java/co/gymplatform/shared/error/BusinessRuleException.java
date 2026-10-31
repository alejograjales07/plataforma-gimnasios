package co.gymplatform.shared.error;

import org.springframework.http.HttpStatus;

/** Los datos tienen un formato valido, pero violan una regla de negocio (400). */
public class BusinessRuleException extends ApiException {

	public BusinessRuleException(String code, String title, String detail) {
		super(HttpStatus.BAD_REQUEST, code, title, detail);
	}

}
