package co.gymplatform.identity.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.identity.api.RegistrationController.MessageResponse;
import co.gymplatform.identity.application.AuthenticatedUser;
import co.gymplatform.identity.application.PasswordService;

@RestController
public class PasswordController {

	private final PasswordService passwordService;

	public PasswordController(PasswordService passwordService) {
		this.passwordService = passwordService;
	}

	/** POST /api/v1/auth/password/forgot -> 202 neutro, exista o no la cuenta. */
	@PostMapping("/api/v1/auth/password/forgot")
	@ResponseStatus(HttpStatus.ACCEPTED)
	public MessageResponse forgot(@Valid @RequestBody ForgotPasswordRequest request) {
		passwordService.requestReset(request.email());
		return new MessageResponse("Si existe una cuenta con ese correo, te enviamos instrucciones.");
	}

	/** POST /api/v1/auth/password/reset -> nueva contrasena con el token del correo. */
	@PostMapping("/api/v1/auth/password/reset")
	public MessageResponse reset(@Valid @RequestBody ResetPasswordRequest request) {
		passwordService.reset(request.token(), request.newPassword());
		return new MessageResponse("Tu contraseña fue actualizada. Inicia sesión con la nueva contraseña.");
	}

	/** POST /api/v1/me/password -> cambiar la contrasena con sesion iniciada. */
	@PostMapping("/api/v1/me/password")
	public MessageResponse change(@AuthenticationPrincipal AuthenticatedUser user,
			@Valid @RequestBody ChangePasswordRequest request) {
		passwordService.change(user, request.currentPassword(), request.newPassword());
		return new MessageResponse("Tu contraseña fue actualizada. Se cerraron tus otras sesiones.");
	}

	public record ForgotPasswordRequest(
			@NotBlank(message = "El correo es obligatorio")
			@Size(max = 254, message = "El correo es demasiado largo")
			String email) {
	}

	public record ResetPasswordRequest(
			@NotBlank(message = "El token es obligatorio")
			@Size(max = 100, message = "El token no es válido")
			String token,

			@NotNull(message = "La contraseña nueva es obligatoria")
			String newPassword) {

		@Override
		public String toString() {
			return "ResetPasswordRequest[***]";
		}

	}

	public record ChangePasswordRequest(
			@NotBlank(message = "La contraseña actual es obligatoria")
			@Size(max = 128, message = "La contraseña actual no es válida")
			String currentPassword,

			@NotNull(message = "La contraseña nueva es obligatoria")
			String newPassword) {

		@Override
		public String toString() {
			return "ChangePasswordRequest[***]";
		}

	}

}
