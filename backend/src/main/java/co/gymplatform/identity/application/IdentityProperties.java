package co.gymplatform.identity.application;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuracion del modulo identity (prefijo "gym.identity" en application.yaml).
 */
@ConfigurationProperties(prefix = "gym.identity")
public record IdentityProperties(
		String dataPolicyVersion,
		Duration emailVerificationTtl,
		String emailVerificationLink,
		Duration passwordResetTtl,
		String passwordResetLink,
		boolean breachedPasswordCheck,
		List<String> reservedAliases) {

	public IdentityProperties {
		emailVerificationTtl = emailVerificationTtl == null ? Duration.ofHours(24) : emailVerificationTtl;
		passwordResetTtl = passwordResetTtl == null ? Duration.ofMinutes(30) : passwordResetTtl;
		reservedAliases = reservedAliases == null ? List.of() : List.copyOf(reservedAliases);
	}

}
