package co.gymplatform.payments.application.gateway;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

/**
 * Llama a la API de reportes de PayU (sandbox o produccion). Nunca escribe
 * las credenciales ni datos del comprador en los registros.
 */
@Component
public class HttpPayuApi implements PayuApi {

	private static final Logger log = LoggerFactory.getLogger(HttpPayuApi.class);

	static final String SANDBOX_URL = "https://sandbox.api.payulatam.com/reports-api/4.0/service.cgi";
	static final String PRODUCTION_URL = "https://api.payulatam.com/reports-api/4.0/service.cgi";

	private final String apiLogin;
	private final String apiKey;
	private final String url;
	private final JsonMapper jsonMapper;
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

	public HttpPayuApi(@Value("${gym.payments.payu.api-login:}") String apiLogin,
			@Value("${gym.payments.payu.api-key:}") String apiKey,
			@Value("${gym.payments.payu.sandbox:true}") boolean sandbox, JsonMapper jsonMapper) {
		this.apiLogin = apiLogin;
		this.apiKey = apiKey;
		this.url = sandbox ? SANDBOX_URL : PRODUCTION_URL;
		this.jsonMapper = jsonMapper;
	}

	@Override
	public Optional<GatewayNotification> findByReference(UUID orderId) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("test", false);
		body.put("language", "es");
		body.put("command", "ORDER_DETAIL_BY_REFERENCE_CODE");
		body.put("merchant", Map.of("apiLogin", apiLogin, "apiKey", apiKey));
		body.put("details", Map.of("referenceCode", orderId.toString()));
		HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15))
				.header("Content-Type", "application/json; charset=utf-8")
				// Sin este encabezado PayU responde en XML.
				.header("Accept", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(jsonMapper.writeValueAsString(body))).build();
		try {
			HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() != 200) {
				log.warn("PayU respondio {} a la consulta de la orden {}", response.statusCode(), orderId);
				throw new GatewayUnavailableException("PAYU_HTTP_" + response.statusCode());
			}
			return PayuReports.parse(jsonMapper.readTree(response.body()), orderId);
		}
		catch (IOException ex) {
			log.warn("No se pudo consultar PayU para la orden {} ({})", orderId, ex.getClass().getSimpleName());
			throw new GatewayUnavailableException("PAYU_UNREACHABLE", ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new GatewayUnavailableException("PAYU_INTERRUPTED", ex);
		}
		catch (GatewayUnavailableException ex) {
			throw ex;
		}
		catch (RuntimeException ex) {
			// Respuesta que no es JSON o tiene otra forma.
			log.warn("Respuesta inesperada de PayU para la orden {} ({})", orderId, ex.getClass().getSimpleName());
			throw new GatewayUnavailableException("PAYU_BAD_RESPONSE", ex);
		}
	}

}
