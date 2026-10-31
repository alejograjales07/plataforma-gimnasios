package co.gymplatform.shared.error;

import org.springframework.http.HttpStatusCode;

/**
 * Codigos estables para errores genericos (los que no son de negocio).
 * Garantizan que TODA respuesta de error tenga un campo "code".
 */
public final class ErrorCodes {

	public static final String UNAUTHENTICATED = "UNAUTHENTICATED";
	public static final String FORBIDDEN = "FORBIDDEN";
	public static final String NOT_FOUND = "NOT_FOUND";
	public static final String INTERNAL_ERROR = "INTERNAL_ERROR";

	private ErrorCodes() {
	}

	public static String forStatus(HttpStatusCode status) {
		return switch (status.value()) {
			case 400 -> "BAD_REQUEST";
			case 401 -> UNAUTHENTICATED;
			case 403 -> FORBIDDEN;
			case 404 -> NOT_FOUND;
			case 405 -> "METHOD_NOT_ALLOWED";
			case 406 -> "NOT_ACCEPTABLE";
			case 409 -> "CONFLICT";
			case 413 -> "PAYLOAD_TOO_LARGE";
			case 415 -> "UNSUPPORTED_MEDIA_TYPE";
			case 429 -> "TOO_MANY_REQUESTS";
			default -> status.is5xxServerError() ? INTERNAL_ERROR : "REQUEST_ERROR";
		};
	}

}
