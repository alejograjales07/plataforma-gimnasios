package co.gymplatform.shared.error;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Convierte TODOS los errores de la API al formato Problem Details (RFC 9457).
 *
 * - Errores propios del framework (ruta inexistente, metodo no permitido,
 *   JSON mal formado...): los maneja la clase padre ResponseEntityExceptionHandler.
 * - Errores de negocio (ApiException): se traducen con su codigo propio.
 * - Cualquier otro error: 500 generico. El detalle real solo va al log,
 *   NUNCA a la respuesta (no se revelan trazas ni mensajes internos).
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	public static final String CODE_PROPERTY = "code";

	@ExceptionHandler(ApiException.class)
	ResponseEntity<ProblemDetail> handleApiException(ApiException ex) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(ex.getStatus(), ex.getMessage());
		problem.setTitle(ex.getTitle());
		problem.setProperty(CODE_PROPERTY, ex.getCode());
		return ResponseEntity.status(ex.getStatus()).body(problem);
	}

	@ExceptionHandler(Exception.class)
	ResponseEntity<ProblemDetail> handleUnexpected(Exception ex) {
		log.error("Error no controlado", ex);
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
				"Ocurrió un error inesperado. Intenta de nuevo más tarde.");
		problem.setTitle("Error interno");
		problem.setProperty(CODE_PROPERTY, ErrorCodes.INTERNAL_ERROR);
		return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(problem);
	}

	/**
	 * Errores del framework (ruta inexistente, metodo no permitido, JSON mal
	 * formado...): se les anade el "code" estable y, en el 404, se reemplaza el
	 * mensaje tecnico de Spring por uno neutral.
	 */
	@Override
	protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
			HttpStatusCode statusCode, WebRequest request) {
		ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
		if (response != null && response.getBody() instanceof ProblemDetail problem) {
			if (problem.getProperties() == null || !problem.getProperties().containsKey(CODE_PROPERTY)) {
				problem.setProperty(CODE_PROPERTY, ErrorCodes.forStatus(statusCode));
			}
			if (statusCode.value() == HttpStatus.NOT_FOUND.value()) {
				problem.setDetail("El recurso solicitado no existe.");
			}
			if (ex instanceof HttpMessageNotReadableException) {
				problem.setTitle("Solicitud no válida");
				problem.setDetail("El cuerpo de la petición no es un JSON válido o tiene valores no permitidos.");
			}
		}
		return response;
	}

	/**
	 * Errores de validacion de los datos de entrada (Bean Validation).
	 * Se devuelve la lista de campos con su mensaje, pero NUNCA el valor
	 * enviado (podria ser una contrasena).
	 */
	@Override
	protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
				.map(error -> Map.of(
						"field", error.getField(),
						"message", error.getDefaultMessage() == null ? "Valor no valido" : error.getDefaultMessage()))
				.toList();
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
				"Uno o más campos no son válidos.");
		problem.setTitle("Datos no válidos");
		problem.setProperty(CODE_PROPERTY, "VALIDATION_FAILED");
		problem.setProperty("errors", errors);
		return ResponseEntity.badRequest().body(problem);
	}

}
