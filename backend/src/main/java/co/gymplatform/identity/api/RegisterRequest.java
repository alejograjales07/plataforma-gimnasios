package co.gymplatform.identity.api;

import java.time.LocalDate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import co.gymplatform.identity.application.RegistrationCommand;
import co.gymplatform.identity.domain.DocumentType;

/**
 * Cuerpo de POST /api/v1/auth/register. Aqui se valida el FORMATO;
 * las reglas de negocio estan en RegistrationService.
 * Los patrones coinciden con las restricciones CHECK de la migracion V2.
 */
public record RegisterRequest(
		@NotBlank(message = "El correo es obligatorio")
		@Size(max = 254, message = "El correo es demasiado largo")
		@Pattern(regexp = "^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$", message = "El correo no tiene un formato válido")
		String email,

		@NotNull(message = "La contraseña es obligatoria")
		String password,

		@NotBlank(message = "Los nombres son obligatorios")
		@Size(max = 100, message = "Los nombres son demasiado largos")
		String firstNames,

		@NotBlank(message = "Los apellidos son obligatorios")
		@Size(max = 100, message = "Los apellidos son demasiado largos")
		String lastNames,

		@NotNull(message = "El tipo de documento es obligatorio")
		DocumentType documentType,

		@NotBlank(message = "El número de documento es obligatorio")
		@Pattern(regexp = "^[A-Za-z0-9]{3,30}$", message = "El número de documento solo admite letras y números (3 a 30)")
		String documentNumber,

		@NotNull(message = "La fecha de nacimiento es obligatoria")
		@Past(message = "La fecha de nacimiento debe estar en el pasado")
		LocalDate birthDate,

		@Pattern(regexp = "^\\+[1-9][0-9]{6,14}$", message = "El teléfono debe tener formato internacional, por ejemplo +573001234567")
		String phone,

		@NotBlank(message = "El alias es obligatorio")
		@Pattern(regexp = "^[A-Za-z0-9_.]{3,30}$", message = "El alias admite de 3 a 30 letras, números, _ o .")
		String alias,

		@NotBlank(message = "Debes aceptar la política de tratamiento de datos")
		String acceptedPolicyVersion) {

	public RegistrationCommand toCommand() {
		return new RegistrationCommand(email, password, firstNames, lastNames, documentType, documentNumber,
				birthDate, phone, alias, acceptedPolicyVersion);
	}

	/** Evita que la contrasena aparezca por accidente en un log. */
	@Override
	public String toString() {
		return "RegisterRequest[email=" + email + ", alias=" + alias + "]";
	}

}
