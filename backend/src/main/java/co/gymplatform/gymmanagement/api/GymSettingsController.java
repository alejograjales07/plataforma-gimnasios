package co.gymplatform.gymmanagement.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.gymmanagement.application.GymSettingsAdminService;
import co.gymplatform.gymmanagement.application.GymSettingsAdminService.GymSettingsView;
import co.gymplatform.gymmanagement.application.GymSettingsAdminService.SettingsUpdate;
import co.gymplatform.gymmanagement.domain.GymRules;
import co.gymplatform.identity.application.AuthenticatedUser;

/** Configuracion del gimnasio (solo el administrador general). */
@RestController
@RequestMapping("/api/v1/admin/gym-settings")
public class GymSettingsController {

	private final GymSettingsAdminService service;

	public GymSettingsController(GymSettingsAdminService service) {
		this.service = service;
	}

	@GetMapping
	public GymSettingsView get(@AuthenticationPrincipal AuthenticatedUser user) {
		return service.get(user.userId());
	}

	/** Reemplaza toda la configuracion editable (PUT completo). */
	@PutMapping
	public GymSettingsView update(@AuthenticationPrincipal AuthenticatedUser user,
			@Valid @RequestBody SettingsRequest request) {
		return service.update(user.userId(), request.toUpdate());
	}

	public record SettingsRequest(
			@NotBlank(message = "El nombre es obligatorio") @Size(max = 240, message = "El nombre es demasiado largo")
			String name,

			@Size(max = 400, message = "La razón social es demasiado larga")
			String legalName,

			@Size(max = 60, message = "El NIT es demasiado largo")
			String taxId,

			@NotBlank(message = "La zona horaria es obligatoria") @Size(max = 50, message = "Zona horaria no válida")
			String timezone,

			@Email(message = "El correo no es válido") @Size(max = 254, message = "El correo es demasiado largo")
			String contactEmail,

			@Size(max = 60, message = "El teléfono es demasiado largo")
			String contactPhone,

			@NotNull(message = "Indica los días de gracia")
			@Min(value = 0, message = "Mínimo 0 días") @Max(value = 30, message = "Máximo 30 días")
			Integer graceDays,

			@NotNull(message = "Indica las reglas") @Valid
			RulesRequest rules) {

		SettingsUpdate toUpdate() {
			return new SettingsUpdate(name, legalName, taxId, timezone, contactEmail, contactPhone, graceDays,
					rules.toRules());
		}

	}

	/** Mismos rangos que las restricciones de la base de datos (V15 y V17). */
	public record RulesRequest(
			@NotNull @Min(value = 1, message = "Mínimo 1 día") @Max(value = 30, message = "Máximo 30 días")
			Integer classBookingWindowDays,

			@NotNull @Min(value = 0, message = "Mínimo 0 horas") @Max(value = 72, message = "Máximo 72 horas")
			Integer classCancelBeforeHours,

			@NotNull @Min(value = 1, message = "Mínimo 1") @Max(value = 20, message = "Máximo 20")
			Integer maxActiveReservations,

			@NotNull @Min(value = 1, message = "Mínimo 1 semana") @Max(value = 8, message = "Máximo 8 semanas")
			Integer classSessionsAheadWeeks,

			@NotNull @Min(value = 0, message = "Mínimo 0 horas") @Max(value = 168, message = "Máximo 168 horas")
			Integer personalCancelBeforeHours,

			@NotNull @Min(value = 7, message = "Mínimo 7 días") @Max(value = 180, message = "Máximo 180 días")
			Integer instructorSlotsAheadDays,

			@NotNull @Min(value = 1, message = "Mínimo 1 día") @Max(value = 90, message = "Máximo 90 días")
			Integer ratingWindowDays,

			@NotNull @Min(value = 1, message = "Mínimo 1 día") @Max(value = 60, message = "Máximo 60 días")
			Integer expiringSoonDays,

			@NotNull @Min(value = 1, message = "Mínimo 1 día") @Max(value = 30, message = "Máximo 30 días")
			Integer membershipReminderFirstDays,

			@NotNull @Min(value = 0, message = "Mínimo 0 días") @Max(value = 30, message = "Máximo 30 días")
			Integer membershipReminderSecondDays,

			@NotNull @Min(value = 0, message = "Mínimo 0 horas") @Max(value = 24, message = "Máximo 24 horas")
			Integer classReminderHours,

			@NotNull @Min(value = 30, message = "Mínimo 30 días") @Max(value = 365, message = "Máximo 365 días")
			Integer notificationRetentionDays,

			@NotNull(message = "Indica si la comunidad exige membresía vigente")
			Boolean communityRequiresActiveMembership) {

		GymRules toRules() {
			return new GymRules(classBookingWindowDays, classCancelBeforeHours, maxActiveReservations,
					classSessionsAheadWeeks, personalCancelBeforeHours, instructorSlotsAheadDays, ratingWindowDays,
					expiringSoonDays, membershipReminderFirstDays, membershipReminderSecondDays, classReminderHours,
					notificationRetentionDays, communityRequiresActiveMembership);
		}

	}

}
