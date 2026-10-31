package co.gymplatform.identity.api;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.identity.application.RegistrationService;

@RestController
@RequestMapping("/api/v1/auth")
public class RegistrationController {

	static final String NEUTRAL_MESSAGE =
			"Si los datos son válidos, recibirás un correo para activar tu cuenta.";

	private final RegistrationService registrationService;

	public RegistrationController(RegistrationService registrationService) {
		this.registrationService = registrationService;
	}

	/**
	 * POST /api/v1/auth/register -> 202 Accepted con un mensaje neutro.
	 * Nunca confirma ni niega si el correo o el documento ya existian.
	 */
	@PostMapping("/register")
	@ResponseStatus(HttpStatus.ACCEPTED)
	public MessageResponse register(@Valid @RequestBody RegisterRequest request) {
		registrationService.register(request.toCommand());
		return new MessageResponse(NEUTRAL_MESSAGE);
	}

	public record MessageResponse(String message) {
	}

}
