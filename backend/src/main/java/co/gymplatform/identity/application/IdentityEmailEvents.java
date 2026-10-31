package co.gymplatform.identity.application;

/**
 * Eventos que provocan correos. Se publican dentro de la transaccion, pero el
 * correo se envia SOLO si la transaccion termina bien (ver IdentityEmailListener).
 */
public final class IdentityEmailEvents {

	private IdentityEmailEvents() {
	}

	/** Enviar el enlace para verificar el correo. */
	public record VerificationEmailRequested(String email, String rawToken) {

		@Override
		public String toString() {
			return "VerificationEmailRequested[email=" + email + "]";
		}

	}

	/** Avisar al titular de una cuenta que alguien intento registrarse con sus datos. */
	public record RegistrationAttemptNotice(String email) {
	}

}
