package co.gymplatform.shared.ratelimit;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

import co.gymplatform.shared.security.ProblemDetailsResponseWriter;

/**
 * Limita, POR DIRECCION IP, los endpoints publicos que un atacante podria
 * usar de forma automatizada (adivinar contrasenas, crear cuentas falsas,
 * enviar correos masivos). Si se supera el limite: 429 + "Retry-After".
 *
 * Los limites son generosos a proposito: en el gimnasio muchas personas
 * comparten la misma IP del wifi.
 *
 * IMPORTANTE para el despliegue: se usa la IP de la conexion. Detras de un
 * proxy habra que configurar que IP es confiable (no se debe creer a ciegas
 * el encabezado X-Forwarded-For, que cualquiera puede falsificar).
 */
public class RateLimitFilter extends OncePerRequestFilter {

	private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);

	/** Ruta (POST) -> regla. */
	private static final Map<String, Rule> RULES = Map.of(
			"/api/v1/auth/login", new Rule("login", 20, Duration.ofMinutes(1)),
			"/api/v1/auth/refresh", new Rule("refresh", 60, Duration.ofMinutes(1)),
			"/api/v1/auth/register", new Rule("register", 10, Duration.ofMinutes(10)),
			"/api/v1/auth/password/forgot", new Rule("forgot", 5, Duration.ofMinutes(10)),
			"/api/v1/auth/resend-verification", new Rule("resend", 5, Duration.ofMinutes(10)),
			"/api/v1/auth/password/reset", new Rule("reset", 20, Duration.ofMinutes(10)),
			"/api/v1/auth/verify-email", new Rule("verify", 20, Duration.ofMinutes(10)),
			// Confirmaciones de las pasarelas (Diseno 10): son publicas y cada una
			// rechazada se anota en la base; el limite evita que alguien la llene.
			"/api/v1/payments/webhooks/payu", new Rule("webhook-payu", 120, Duration.ofMinutes(1)),
			"/api/v1/payments/webhooks/simulated", new Rule("webhook-simulated", 120, Duration.ofMinutes(1)));

	private final RateLimiter rateLimiter;
	private final ProblemDetailsResponseWriter writer;

	public RateLimitFilter(RateLimiter rateLimiter, ProblemDetailsResponseWriter writer) {
		this.rateLimiter = rateLimiter;
		this.writer = writer;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !"POST".equals(request.getMethod()) || !RULES.containsKey(request.getRequestURI());
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Rule rule = RULES.get(request.getRequestURI());
		String key = rule.name() + "|" + request.getRemoteAddr();
		Optional<Duration> retryAfter = rateLimiter.tryAcquire(key, rule.limit(), rule.window());
		if (retryAfter.isPresent()) {
			long seconds = Math.max(1, (retryAfter.get().toMillis() + 999) / 1000);
			log.warn("Limite de solicitudes superado: regla={}, ip={}", rule.name(), request.getRemoteAddr());
			response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(seconds));
			writer.write(request, response, HttpStatus.TOO_MANY_REQUESTS, "Demasiadas solicitudes",
					"Hiciste demasiados intentos seguidos. Espera unos minutos y vuelve a intentarlo.",
					"RATE_LIMITED");
			return;
		}
		chain.doFilter(request, response);
	}

	private record Rule(String name, int limit, Duration window) {
	}

}
