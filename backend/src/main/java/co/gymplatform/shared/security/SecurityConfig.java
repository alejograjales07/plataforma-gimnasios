package co.gymplatform.shared.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.SecurityFilterChain;

import co.gymplatform.shared.error.ErrorCodes;

/**
 * Configuracion base de seguridad (Etapa 6, Tarea 6.1).
 *
 * Principio: TODO esta protegido salvo lo que se declara publico aqui.
 * Un endpoint nuevo que alguien olvide proteger queda cerrado por defecto.
 */
@Configuration
public class SecurityConfig {

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, ProblemDetailsResponseWriter writer)
			throws Exception {
		http
			// API sin estado: no se crean sesiones de servidor (Diseno 04 usa tokens).
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			// CSRF afecta a sesiones con cookies del navegador; esta API usara tokens
			// en el encabezado Authorization. La web (BFF) aplicara su propia proteccion.
			.csrf(AbstractHttpConfigurer::disable)
			// Se desactivan los mecanismos de login por defecto de Spring.
			.httpBasic(AbstractHttpConfigurer::disable)
			.formLogin(AbstractHttpConfigurer::disable)
			.logout(AbstractHttpConfigurer::disable)
			.authorizeHttpRequests(auth -> auth
				.requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
				.requestMatchers(HttpMethod.GET, "/api/v1/branches", "/api/v1/branches/**").permitAll()
				.requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/verify-email",
						"/api/v1/auth/resend-verification").permitAll()
				.anyRequest().authenticated())
			.exceptionHandling(errors -> errors
				.authenticationEntryPoint((request, response, ex) -> writer.write(request, response,
						HttpStatus.UNAUTHORIZED, "No autenticado",
						"Debes iniciar sesión para acceder a este recurso.", ErrorCodes.UNAUTHENTICATED))
				.accessDeniedHandler((request, response, ex) -> writer.write(request, response,
						HttpStatus.FORBIDDEN, "Acceso denegado",
						"No tienes permiso para realizar esta acción.", ErrorCodes.FORBIDDEN)));
		return http.build();
	}

	/**
	 * TEMPORAL (hasta la Tarea de inicio de sesion): sin este bean, Spring Boot
	 * crearia un usuario "user" con una contrasena aleatoria. Aqui no existe
	 * ningun usuario; se reemplazara por la autenticacion real con tokens.
	 */
	@Bean
	UserDetailsService noUsersYet() {
		return username -> {
			throw new UsernameNotFoundException("La autenticacion aun no esta implementada");
		};
	}

}
