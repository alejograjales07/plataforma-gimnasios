package co.gymplatform.identity.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.identity.api.RegistrationController.MessageResponse;
import co.gymplatform.identity.application.EmailVerificationService;

@RestController
@RequestMapping("/api/v1/auth")
public class EmailVerificationController {

	private final EmailVerificationService emailVerificationService;

	public EmailVerificationController(EmailVerificationService emailVerificationService) {
		this.emailVerificationService = emailVerificationService;
	}

	/** POST /api/v1/auth/verify-email -> confirma el correo con el token recibido. */
	@PostMapping("/verify-email")
	public MessageResponse verifyEmail(@Valid @RequestBody VerifyEmailRequest request) {
		emailVerificationService.verify(request.token());
		return new MessageResponse("Tu correo fue verificado. Ya puedes iniciar sesión.");
	}

	/** POST /api/v1/auth/resend-verification -> 202 neutro, exista o no la cuenta. */
	@PostMapping("/resend-verification")
	@ResponseStatus(HttpStatus.ACCEPTED)
	public MessageResponse resend(@Valid @RequestBody ResendVerificationRequest request) {
		emailVerificationService.resend(request.email());
		return new MessageResponse(
				"Si existe una cuenta pendiente con ese correo, te enviamos un nuevo enlace.");
	}

	public record VerifyEmailRequest(
			@NotBlank(message = "El token es obligatorio")
			@Size(max = 100, message = "El token no es válido")
			String token) {
	}

	public record ResendVerificationRequest(
			@NotBlank(message = "El correo es obligatorio")
			@Size(max = 254, message = "El correo es demasiado largo")
			String email) {
	}

}
