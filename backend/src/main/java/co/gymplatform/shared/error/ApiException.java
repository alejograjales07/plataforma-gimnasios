package co.gymplatform.shared.error;

import org.springframework.http.HttpStatus;

/**
 * Error de negocio que debe llegar al cliente como Problem Details (RFC 9457).
 *
 * - status: codigo HTTP.
 * - code:   identificador estable que usan las apps para decidir que hacer.
 * - title:  resumen corto y legible.
 * - detail: explicacion para mostrar al usuario. Nunca datos internos.
 */
public abstract class ApiException extends RuntimeException {

	private final HttpStatus status;
	private final String code;
	private final String title;

	protected ApiException(HttpStatus status, String code, String title, String detail) {
		super(detail);
		this.status = status;
		this.code = code;
		this.title = title;
	}

	public HttpStatus getStatus() {
		return status;
	}

	public String getCode() {
		return code;
	}

	public String getTitle() {
		return title;
	}

}
