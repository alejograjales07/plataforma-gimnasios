package co.gymplatform.identity.infrastructure;

import java.util.Base64;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

import co.gymplatform.identity.application.JwtProperties;

/**
 * Firma (HS256) y verificacion de los tokens de acceso (Diseno 04).
 * Si el secreto falta o es demasiado corto, la aplicacion NO arranca:
 * es preferible fallar al inicio que funcionar con tokens debiles.
 */
@Configuration
public class JwtConfig {

	private static final int MIN_SECRET_BYTES = 32;

	@Bean
	SecretKey jwtSigningKey(JwtProperties properties) {
		if (properties.secret() == null || properties.secret().isBlank()) {
			throw new IllegalStateException(
					"Falta el secreto de los JWT: define la variable JWT_SECRET (ver backend/.env.example)");
		}
		byte[] bytes;
		try {
			bytes = Base64.getDecoder().decode(properties.secret().strip());
		}
		catch (IllegalArgumentException ex) {
			throw new IllegalStateException("JWT_SECRET debe estar en Base64", ex);
		}
		if (bytes.length < MIN_SECRET_BYTES) {
			throw new IllegalStateException("JWT_SECRET debe tener al menos " + MIN_SECRET_BYTES + " bytes");
		}
		return new SecretKeySpec(bytes, "HmacSHA256");
	}

	@Bean
	JwtEncoder jwtEncoder(SecretKey jwtSigningKey) {
		return new NimbusJwtEncoder(new ImmutableSecret<>(jwtSigningKey));
	}

	@Bean
	JwtDecoder jwtDecoder(SecretKey jwtSigningKey) {
		// Verifica firma y expiracion de cada token recibido.
		return NimbusJwtDecoder.withSecretKey(jwtSigningKey).macAlgorithm(MacAlgorithm.HS256).build();
	}

}
