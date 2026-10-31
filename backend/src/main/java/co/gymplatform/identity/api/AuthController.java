package co.gymplatform.identity.api;

import java.time.Duration;
import java.time.Instant;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.identity.application.AuthenticatedUser;
import co.gymplatform.identity.application.AuthenticationService;
import co.gymplatform.identity.application.AuthenticationService.TokenPair;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

	private final AuthenticationService authenticationService;

	public AuthController(AuthenticationService authenticationService) {
		this.authenticationService = authenticationService;
	}

	/** POST /api/v1/auth/login -> token de acceso (15 min) + token de renovacion (30 dias). */
	@PostMapping("/login")
	public TokenResponse login(@Valid @RequestBody LoginRequest request,
			@RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
		return TokenResponse.from(authenticationService.login(request.email(), request.password(),
				request.deviceName(), userAgent));
	}

	/** POST /api/v1/auth/refresh -> par de tokens nuevo; el anterior deja de servir. */
	@PostMapping("/refresh")
	public TokenResponse refresh(@Valid @RequestBody RefreshRequest request) {
		return TokenResponse.from(authenticationService.refresh(request.refreshToken()));
	}

	/** POST /api/v1/auth/logout -> cierra la sesion actual (requiere token de acceso). */
	@PostMapping("/logout")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void logout(@AuthenticationPrincipal AuthenticatedUser user) {
		authenticationService.logout(user.sessionId());
	}

	public record LoginRequest(
			@NotBlank(message = "El correo es obligatorio")
			@Size(max = 254, message = "El correo es demasiado largo")
			String email,

			@NotBlank(message = "La contraseña es obligatoria")
			@Size(max = 128, message = "La contraseña es demasiado larga")
			String password,

			@Size(max = 100, message = "El nombre del dispositivo es demasiado largo")
			String deviceName) {

		@Override
		public String toString() {
			return "LoginRequest[email=" + email + "]";
		}

	}

	public record RefreshRequest(
			@NotBlank(message = "El token de renovación es obligatorio")
			@Size(max = 100, message = "El token de renovación no es válido")
			String refreshToken) {

		@Override
		public String toString() {
			return "RefreshRequest[***]";
		}

	}

	public record TokenResponse(String tokenType, String accessToken, long expiresIn, String refreshToken,
			Instant refreshTokenExpiresAt) {

		static TokenResponse from(TokenPair pair) {
			long expiresIn = Math.max(0, Duration.between(Instant.now(), pair.accessTokenExpiresAt()).toSeconds());
			return new TokenResponse("Bearer", pair.accessToken(), expiresIn, pair.refreshToken(),
					pair.refreshTokenExpiresAt());
		}

		@Override
		public String toString() {
			return "TokenResponse[expiresIn=" + expiresIn + "]";
		}

	}

}
