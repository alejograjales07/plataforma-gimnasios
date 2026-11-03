package co.gymplatform.classes.api;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.classes.application.InstructorAuthorizationService;
import co.gymplatform.classes.application.InstructorAuthorizationService.AuthorizationView;
import co.gymplatform.classes.application.InstructorAuthorizationService.InstructorProfileText;
import co.gymplatform.classes.application.InstructorAuthorizationService.Revocation;
import co.gymplatform.classes.application.InstructorProfileService;
import co.gymplatform.classes.application.InstructorProfileService.DirectoryEntry;
import co.gymplatform.classes.application.InstructorProfileService.MyInstructor;
import co.gymplatform.identity.application.AuthenticatedUser;

/**
 * Instructores: directorio para miembros, solicitud y perfil propio, y
 * panel de autorizaciones por sede. Los permisos los exigen los servicios.
 */
@RestController
public class InstructorController {

	private final InstructorAuthorizationService authorizationService;
	private final InstructorProfileService profileService;

	public InstructorController(InstructorAuthorizationService authorizationService,
			InstructorProfileService profileService) {
		this.authorizationService = authorizationService;
		this.profileService = profileService;
	}

	// ----------------------------------------------------------- miembros

	/** GET /api/v1/instructors?branchId=... -> instructores aprobados en esa sede. */
	@GetMapping("/api/v1/instructors")
	public List<DirectoryEntry> directory(@AuthenticationPrincipal AuthenticatedUser user,
			@RequestParam UUID branchId) {
		return profileService.directory(user.userId(), branchId);
	}

	// --------------------------------------------------------- instructor

	@PostMapping("/api/v1/me/instructor-applications")
	@ResponseStatus(HttpStatus.CREATED)
	public MyInstructor apply(@AuthenticationPrincipal AuthenticatedUser user,
			@Valid @RequestBody ApplicationRequest request) {
		return profileService.apply(user.userId(), request.branchIds(), request.text());
	}

	@GetMapping("/api/v1/me/instructor")
	public MyInstructor mine(@AuthenticationPrincipal AuthenticatedUser user) {
		return profileService.mine(user.userId());
	}

	@PatchMapping("/api/v1/me/instructor-profile")
	public MyInstructor updateProfile(@AuthenticationPrincipal AuthenticatedUser user,
			@Valid @RequestBody ProfileRequest request) {
		return profileService.updateProfile(user.userId(), request.text());
	}

	// -------------------------------------------------------------- panel

	/** Alta directa de un instructor del gimnasio (queda aprobado en la sede). */
	@PostMapping("/api/v1/admin/instructors")
	@ResponseStatus(HttpStatus.CREATED)
	public AuthorizationView createInternal(@AuthenticationPrincipal AuthenticatedUser user,
			@Valid @RequestBody InternalInstructorRequest request) {
		return authorizationService.createInternal(user.userId(), request.emailOrAlias(), request.branchId(),
				InstructorProfileService.text(new InstructorProfileText(request.displayName(), request.specialties(),
						request.bio())));
	}

	/** GET /api/v1/admin/instructor-authorizations?branchId=...[&status=PENDING] */
	@GetMapping("/api/v1/admin/instructor-authorizations")
	public List<AuthorizationView> list(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam UUID branchId,
			@RequestParam(required = false) String status) {
		return authorizationService.list(user.userId(), branchId, status);
	}

	@PostMapping("/api/v1/admin/instructor-authorizations/{id}/approve")
	public AuthorizationView approve(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		return authorizationService.approve(user.userId(), id);
	}

	@PostMapping("/api/v1/admin/instructor-authorizations/{id}/reject")
	public AuthorizationView reject(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@Valid @RequestBody ReasonRequest request) {
		return authorizationService.reject(user.userId(), id, request.reason());
	}

	@PostMapping("/api/v1/admin/instructor-authorizations/{id}/revoke")
	public Revocation revoke(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@Valid @RequestBody ReasonRequest request) {
		return authorizationService.revoke(user.userId(), id, request.reason());
	}

	// ------------------------------------------------------------ cuerpos

	/** Los limites exactos (80, 300 y 1000) los aplica el servicio sobre el texto limpio. */
	public record ApplicationRequest(
			@NotEmpty(message = "Elige al menos una sede")
			@Size(max = 10, message = "Máximo 10 sedes por solicitud")
			Set<UUID> branchIds,

			@NotBlank(message = "El nombre profesional es obligatorio")
			@Size(max = 160, message = "El nombre profesional es demasiado largo")
			String displayName,

			@Size(max = 600, message = "Las especialidades son demasiado largas")
			String specialties,

			@Size(max = 2000, message = "La biografía es demasiado larga")
			String bio) {

		InstructorProfileText text() {
			return new InstructorProfileText(displayName, specialties, bio);
		}

	}

	public record ProfileRequest(
			@NotBlank(message = "El nombre profesional es obligatorio")
			@Size(max = 160, message = "El nombre profesional es demasiado largo")
			String displayName,

			@Size(max = 600, message = "Las especialidades son demasiado largas")
			String specialties,

			@Size(max = 2000, message = "La biografía es demasiado larga")
			String bio) {

		InstructorProfileText text() {
			return new InstructorProfileText(displayName, specialties, bio);
		}

	}

	public record InternalInstructorRequest(
			@NotBlank(message = "Indica el correo o alias de la cuenta")
			@Size(max = 254, message = "Demasiado largo")
			String emailOrAlias,

			@NotNull(message = "Indica la sede")
			UUID branchId,

			@Size(max = 160, message = "El nombre profesional es demasiado largo")
			String displayName,

			@Size(max = 600, message = "Las especialidades son demasiado largas")
			String specialties,

			@Size(max = 2000, message = "La biografía es demasiado larga")
			String bio) {
	}

	public record ReasonRequest(
			@NotBlank(message = "El motivo es obligatorio")
			@Size(max = 1000, message = "El motivo es demasiado largo")
			String reason) {
	}

}
