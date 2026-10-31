package co.gymplatform.shared.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Reloj de la aplicacion. Inyectarlo (en lugar de llamar a Instant.now())
 * permite que las pruebas controlen la fecha y hora.
 */
@Configuration
public class ClockConfig {

	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}

}
