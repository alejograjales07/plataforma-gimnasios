package co.gymplatform.identity.application;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Configuracion de los tokens (prefijo "gym.security.jwt"). */
@ConfigurationProperties(prefix = "gym.security.jwt")
public record JwtProperties(String secret, Duration accessTokenTtl, Duration refreshTokenTtl) {

	public JwtProperties {
		accessTokenTtl = accessTokenTtl == null ? Duration.ofMinutes(15) : accessTokenTtl;
		refreshTokenTtl = refreshTokenTtl == null ? Duration.ofDays(30) : refreshTokenTtl;
	}

	/** Evita que el secreto aparezca por accidente en un log. */
	@Override
	public String toString() {
		return "JwtProperties[accessTokenTtl=" + accessTokenTtl + ", refreshTokenTtl=" + refreshTokenTtl + "]";
	}

}
