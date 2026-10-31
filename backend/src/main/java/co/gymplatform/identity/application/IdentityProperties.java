package co.gymplatform.identity.application;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuracion del modulo identity (prefijo "gym.identity" en application.yaml).
 */
@ConfigurationProperties(prefix = "gym.identity")
public record IdentityProperties(
		String dataPolicyVersion,
		boolean breachedPasswordCheck,
		List<String> reservedAliases) {

	public IdentityProperties {
		reservedAliases = reservedAliases == null ? List.of() : List.copyOf(reservedAliases);
	}

}
