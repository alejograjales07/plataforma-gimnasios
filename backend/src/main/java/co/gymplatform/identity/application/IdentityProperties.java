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
		boolean breachedPasswordCheck,
		List<String> reservedAliases) {

	public IdentityProperties {
		emailVerificationTtl = emailVerificationTtl == null ? Duration.ofHours(24) : emailVerificationTtl;
		reservedAliases = reservedAliases == null ? List.of() : List.copyOf(reservedAliases);
	}

}
