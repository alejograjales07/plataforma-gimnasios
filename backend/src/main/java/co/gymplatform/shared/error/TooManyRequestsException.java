package co.gymplatform.shared.error;

import org.springframework.http.HttpStatus;

/** Se supero un limite de uso (429). */
public class TooManyRequestsException extends ApiException {

	public TooManyRequestsException(String detail) {
		super(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Demasiadas solicitudes", detail);
	}

	/** Limite diario de uso (publicaciones, comentarios, noticias...). */
	public static TooManyRequestsException dailyLimit(String detail) {
		return new TooManyRequestsException("DAILY_LIMIT_REACHED", "Límite diario alcanzado", detail);
	}

	private TooManyRequestsException(String code, String title, String detail) {
		super(HttpStatus.TOO_MANY_REQUESTS, code, title, detail);
	}

}
