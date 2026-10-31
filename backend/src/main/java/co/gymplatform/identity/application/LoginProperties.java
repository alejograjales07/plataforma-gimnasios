package co.gymplatform.identity.application;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Proteccion contra fuerza bruta en el inicio de sesion (prefijo "gym.security.login"). */
@ConfigurationProperties(prefix = "gym.security.login")
public record LoginProperties(int maxFailedAttempts, Duration lockDuration) {

	public LoginProperties {
		maxFailedAttempts = maxFailedAttempts <= 0 ? 5 : maxFailedAttempts;
		lockDuration = lockDuration == null ? Duration.ofMinutes(15) : lockDuration;
	}

}
