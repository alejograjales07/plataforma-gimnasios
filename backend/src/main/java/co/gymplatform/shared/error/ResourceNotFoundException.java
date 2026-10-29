package co.gymplatform.shared.error;

import org.springframework.http.HttpStatus;

/**
 * El recurso no existe o la persona no tiene permitido saber que existe
 * (en ambos casos se responde 404, ver Diseno 02).
 */
public class ResourceNotFoundException extends ApiException {

	public ResourceNotFoundException(String code, String title, String detail) {
		super(HttpStatus.NOT_FOUND, code, title, detail);
	}

}
