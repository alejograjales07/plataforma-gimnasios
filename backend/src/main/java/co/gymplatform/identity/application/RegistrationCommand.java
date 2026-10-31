package co.gymplatform.identity.application;

import java.time.LocalDate;

import co.gymplatform.identity.domain.DocumentType;

/** Datos para registrar una cuenta, ya validados en su formato por la API. */
public record RegistrationCommand(
		String email,
		String password,
		String firstNames,
		String lastNames,
		DocumentType documentType,
		String documentNumber,
		LocalDate birthDate,
		String phone,
		String alias,
		String acceptedPolicyVersion) {

	/** Evita que la contrasena aparezca por accidente en un log. */
	@Override
	public String toString() {
		return "RegistrationCommand[email=" + email + ", alias=" + alias + "]";
	}

}
