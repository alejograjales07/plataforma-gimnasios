package co.gymplatform.shared.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Limite de solicitudes (prefijo "gym.security.rate-limit"). Activado por defecto. */
@ConfigurationProperties(prefix = "gym.security.rate-limit")
public record RateLimitProperties(Boolean enabled) {

	public RateLimitProperties {
		enabled = enabled == null ? Boolean.TRUE : enabled;
	}

}
