package co.gymplatform.notifications.api;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.identity.application.AuthenticatedUser;
import co.gymplatform.notifications.application.NotificationPreferenceService;
import co.gymplatform.notifications.application.NotificationPreferenceService.PreferenceChange;
import co.gymplatform.notifications.application.NotificationPreferenceService.PreferenceView;
import co.gymplatform.notifications.domain.NotificationCategory;

/** Mis preferencias de correo por grupo de avisos. */
@RestController
@RequestMapping("/api/v1/me/notification-preferences")
public class NotificationPreferenceController {

	private final NotificationPreferenceService preferenceService;

	public NotificationPreferenceController(NotificationPreferenceService preferenceService) {
		this.preferenceService = preferenceService;
	}

	@GetMapping
	public List<PreferenceView> get(@AuthenticationPrincipal AuthenticatedUser user) {
		return preferenceService.get(user.userId());
	}

	/** Cambia solo los grupos enviados; los demas se conservan. */
	@PutMapping
	public List<PreferenceView> update(@AuthenticationPrincipal AuthenticatedUser user,
			@Valid @RequestBody PreferencesRequest request) {
		return preferenceService.update(user.userId(),
				request.preferences().stream().map(p -> new PreferenceChange(p.category(), p.emailEnabled()))
						.toList());
	}

	public record PreferencesRequest(
			@NotEmpty(message = "Indica al menos un grupo")
			@Size(max = 10, message = "Demasiados grupos")
			List<@Valid @NotNull(message = "Grupo vacío") PreferenceItem> preferences) {
	}

	public record PreferenceItem(
			@NotNull(message = "Indica el grupo") NotificationCategory category,
			@NotNull(message = "Indica si quieres recibir correos") Boolean emailEnabled) {
	}

}
