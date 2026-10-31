package co.gymplatform.shared.security;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import co.gymplatform.shared.error.GlobalExceptionHandler;
import tools.jackson.databind.json.JsonMapper;

/**
 * Escribe respuestas Problem Details desde los filtros de seguridad.
 *
 * Los errores 401/403 ocurren ANTES de llegar a los controladores, por lo
 * que GlobalExceptionHandler no los ve; esta clase les da el mismo formato.
 */
@Component
public class ProblemDetailsResponseWriter {

	private final JsonMapper jsonMapper;

	public ProblemDetailsResponseWriter(JsonMapper jsonMapper) {
		this.jsonMapper = jsonMapper;
	}

	public void write(HttpServletRequest request, HttpServletResponse response, HttpStatus status,
			String title, String detail, String code) throws IOException {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("type", "about:blank");
		body.put("title", title);
		body.put("status", status.value());
		body.put("detail", detail);
		body.put("instance", request.getRequestURI());
		body.put(GlobalExceptionHandler.CODE_PROPERTY, code);

		response.setStatus(status.value());
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		response.setCharacterEncoding("UTF-8");
		jsonMapper.writeValue(response.getOutputStream(), body);
	}

}
