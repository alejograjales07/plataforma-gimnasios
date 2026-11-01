package co.gymplatform.identity.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.identity.application.AuthenticatedUser;
import co.gymplatform.identity.application.ProfileService;

/** Mi perfil publico (lo que ven los demas en la comunidad). */
@RestController
public class MyProfileController {

	private final ProfileService profileService;

	public MyProfileController(ProfileService profileService) {
		this.profileService = profileService;
	}

	/** PATCH /api/v1/me/profile -> cambia mi biografia (vacia = borrarla). */
	@PatchMapping("/api/v1/me/profile")
	public MyProfile update(@AuthenticationPrincipal AuthenticatedUser user,
			@Valid @RequestBody UpdateProfileRequest request) {
		var profile = profileService.updateBio(user.userId(), request.bio());
		return new MyProfile(profile.alias(), profile.bio());
	}

	public record UpdateProfileRequest(
			// Margen para espacios y saltos de linea que la limpieza elimina;
			// el limite real (300) lo aplica el servicio sobre el texto limpio.
			@Size(max = 600, message = "La biografía es demasiado larga")
			String bio) {
	}

	public record MyProfile(String alias, String bio) {
	}

}
