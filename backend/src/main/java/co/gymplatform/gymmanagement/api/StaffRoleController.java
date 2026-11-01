package co.gymplatform.gymmanagement.api;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.gymmanagement.application.StaffRoleService;
import co.gymplatform.gymmanagement.application.StaffRoleService.StaffAssignment;
import co.gymplatform.identity.application.AuthenticatedUser;

/**
 * Panel de personal: asignar y revocar roles (recepcion, administrador de
 * sede, moderador, administrador general). Los permisos los exige el servicio.
 */
@RestController
@RequestMapping("/api/v1/admin/staff-roles")
public class StaffRoleController {

	private final StaffRoleService staffRoleService;

	public StaffRoleController(StaffRoleService staffRoleService) {
		this.staffRoleService = staffRoleService;
	}

	/** GET /api/v1/admin/staff-roles[?branchId=...] -> personal vigente. */
	@GetMapping
	public List<StaffAssignment> list(@AuthenticationPrincipal AuthenticatedUser user,
			@RequestParam(required = false) UUID branchId) {
		return staffRoleService.list(user.userId(), branchId);
	}

	/** POST /api/v1/admin/staff-roles -> asigna un rol (201). */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public StaffAssignment grant(@AuthenticationPrincipal AuthenticatedUser user,
			@Valid @RequestBody GrantStaffRoleRequest request) {
		return staffRoleService.grant(user.userId(), request.email(), request.role(), request.branchId());
	}

	/** POST /api/v1/admin/staff-roles/{id}/revoke -> revoca (la fila queda como historial). */
	@PostMapping("/{id}/revoke")
	public StaffAssignment revoke(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		return staffRoleService.revoke(user.userId(), id);
	}

	public record GrantStaffRoleRequest(
			@NotBlank(message = "El correo es obligatorio")
			@Email(message = "El correo no tiene un formato válido")
			@Size(max = 254, message = "El correo es demasiado largo")
			String email,

			@NotBlank(message = "El rol es obligatorio")
			@Pattern(regexp = "^[A-Z_]{1,30}$", message = "El rol no tiene un formato válido")
			String role,

			UUID branchId) {
	}

}
