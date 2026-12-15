package co.gymplatform.shared.security;

import jakarta.servlet.DispatcherType;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.firewall.RequestRejectedHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import co.gymplatform.shared.error.ErrorCodes;
import co.gymplatform.shared.ratelimit.RateLimitFilter;
import co.gymplatform.shared.ratelimit.RateLimiter;

/**
 * Configuracion de seguridad (Etapa 6).
 *
 * Principio: TODO esta protegido salvo lo que se declara publico aqui.
 * Un endpoint nuevo que alguien olvide proteger queda cerrado por defecto.
 */
@Configuration
public class SecurityConfig {

	/** Rutas de OpenAPI y Swagger UI (solo existen si springdoc esta encendido). */
	private static final RequestMatcher API_DOCS = new OrRequestMatcher(
			PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/v3/api-docs/**"),
			PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/swagger-ui/**"),
			PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/swagger-ui.html"));

	/**
	 * Spring Security rechaza direcciones sospechosas o mal formadas (por
	 * ejemplo "//", "..", ";"). Sin esto, el rechazo terminaba en la pagina
	 * /error y se respondia 401, que confunde. Ahora: 400 en Problem Details.
	 */
	@Bean
	RequestRejectedHandler requestRejectedHandler(ProblemDetailsResponseWriter writer) {
		return (request, response, ex) -> writer.write(request, response, HttpStatus.BAD_REQUEST,
				"Solicitud no válida", "La dirección de la solicitud no es válida.", "INVALID_REQUEST_PATH");
	}

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, ProblemDetailsResponseWriter writer,
			Converter<Jwt, AbstractAuthenticationToken> jwtToUserConverter, RateLimiter rateLimiter,
			@Value("${springdoc.api-docs.enabled:false}") boolean apiDocsEnabled) throws Exception {
		AuthenticationEntryPoint unauthenticated = (request, response, ex) -> writer.write(request, response,
				HttpStatus.UNAUTHORIZED, "No autenticado",
				"Debes iniciar sesión para acceder a este recurso.", ErrorCodes.UNAUTHENTICATED);
		http
			// API sin estado: no se crean sesiones de servidor (Diseno 04 usa tokens).
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			// CSRF afecta a sesiones con cookies del navegador; esta API usa tokens
			// en el encabezado Authorization. La web (BFF) aplicara su propia proteccion.
			.csrf(AbstractHttpConfigurer::disable)
			// Se desactivan los mecanismos de login por defecto de Spring.
			.httpBasic(AbstractHttpConfigurer::disable)
			.formLogin(AbstractHttpConfigurer::disable)
			.logout(AbstractHttpConfigurer::disable)
			.authorizeHttpRequests(auth -> auth
				// Cuando el servidor reenvia internamente una peticion fallida a la
				// pagina de error, se deja pasar ese reenvio: asi el cliente recibe el
				// codigo real (400, 404...) y no un 401 enganoso. No abre ningun endpoint.
				.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
				// Documentacion de la API: publica SOLO si esta encendida (perfil local).
				.requestMatchers(request -> apiDocsEnabled && API_DOCS.matches(request)).permitAll()
				.requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
				.requestMatchers(HttpMethod.GET, "/api/v1/branches", "/api/v1/branches/**").permitAll()
				.requestMatchers(HttpMethod.GET, "/api/v1/plans").permitAll()
				// Pagos (Diseno 10): la pagina de pago la protege el token aleatorio del
				// enlace y las confirmaciones de las pasarelas, su firma.
				.requestMatchers(HttpMethod.GET, "/pay/*", "/pay/*/return").permitAll()
				.requestMatchers(HttpMethod.POST, "/pay/*/simulated", "/api/v1/payments/webhooks/*").permitAll()
				.requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/verify-email",
						"/api/v1/auth/resend-verification", "/api/v1/auth/login", "/api/v1/auth/refresh",
						"/api/v1/auth/password/forgot", "/api/v1/auth/password/reset").permitAll()
				.anyRequest().authenticated())
			// Limite de solicitudes en los endpoints publicos sensibles (antes de autenticar).
			.addFilterBefore(new RateLimitFilter(rateLimiter, writer), BearerTokenAuthenticationFilter.class)
			// Tokens de acceso JWT: "Authorization: Bearer <token>".
			.oauth2ResourceServer(oauth2 -> oauth2
				.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtToUserConverter))
				.authenticationEntryPoint(unauthenticated))
			.exceptionHandling(errors -> errors
				.authenticationEntryPoint(unauthenticated)
				.accessDeniedHandler((request, response, ex) -> writer.write(request, response,
						HttpStatus.FORBIDDEN, "Acceso denegado",
						"No tienes permiso para realizar esta acción.", ErrorCodes.FORBIDDEN)));
		return http.build();
	}

}
