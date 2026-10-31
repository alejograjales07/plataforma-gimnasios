package co.gymplatform.shared.security;

import java.util.Map;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Hash de contrasenas con Argon2id (Diseno 04, parametros minimos de OWASP):
 * sal 16 bytes, hash 32 bytes, paralelismo 1, memoria 19 MiB, 2 iteraciones.
 *
 * DelegatingPasswordEncoder guarda el hash con el prefijo "{argon2}", lo que
 * permite cambiar parametros o algoritmo en el futuro sin invalidar
 * las contrasenas existentes.
 */
@Configuration
public class PasswordEncoderConfig {

	static final String ARGON2 = "argon2";

	@Bean
	PasswordEncoder passwordEncoder() {
		Argon2PasswordEncoder argon2 = new Argon2PasswordEncoder(16, 32, 1, 19456, 2);
		return new DelegatingPasswordEncoder(ARGON2, Map.of(ARGON2, argon2));
	}

}
