package co.gymplatform.gymmanagement.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.gymmanagement.application.BranchAdminService;
import co.gymplatform.gymmanagement.application.BranchAdminService.NewBranch;
import co.gymplatform.gymmanagement.domain.Branch;
import co.gymplatform.identity.application.AuthenticatedUser;

/**
 * Panel administrativo de sedes. Todas las rutas /api/v1/admin/** requieren
 * sesion; el permiso concreto lo exige el servicio.
 */
@RestController
@RequestMapping("/api/v1/admin/branches")
public class BranchAdminController {

	private final BranchAdminService branchAdminService;

	public BranchAdminController(BranchAdminService branchAdminService) {
		this.branchAdminService = branchAdminService;
	}

	/** GET /api/v1/admin/branches -> todas las sedes, incluidas las inactivas. */
	@GetMapping
	public List<AdminBranchResponse> list(@AuthenticationPrincipal AuthenticatedUser user) {
		return branchAdminService.listAll(user.userId()).stream().map(AdminBranchResponse::from).toList();
	}

	/** POST /api/v1/admin/branches -> crea una sede (201). */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public AdminBranchResponse create(@AuthenticationPrincipal AuthenticatedUser user,
			@Valid @RequestBody CreateBranchRequest request) {
		return AdminBranchResponse.from(branchAdminService.create(user.userId(), new NewBranch(request.name(),
				request.slug(), request.address(), request.city(), request.phone())));
	}

	/** POST /api/v1/admin/branches/{id}/deactivate -> la sede deja de verse en la app. */
	@PostMapping("/{id}/deactivate")
	public AdminBranchResponse deactivate(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		return AdminBranchResponse.from(branchAdminService.changeStatus(user.userId(), id, false));
	}

	/** POST /api/v1/admin/branches/{id}/activate -> la sede vuelve a estar visible. */
	@PostMapping("/{id}/activate")
	public AdminBranchResponse activate(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		return AdminBranchResponse.from(branchAdminService.changeStatus(user.userId(), id, true));
	}

	public record CreateBranchRequest(
			@NotBlank(message = "El nombre es obligatorio")
			@Size(max = 120, message = "El nombre es demasiado largo")
			String name,

			@NotBlank(message = "El identificador es obligatorio")
			@Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$",
					message = "El identificador solo admite minúsculas, números y guiones (por ejemplo: sede-centro)")
			@Size(max = 60, message = "El identificador es demasiado largo")
			String slug,

			@Size(max = 200, message = "La dirección es demasiado larga")
			String address,

			@Size(max = 80, message = "La ciudad es demasiado larga")
			String city,

			@Size(max = 30, message = "El teléfono es demasiado largo")
			String phone) {
	}

	/** Vista administrativa: a diferencia de la publica, incluye estado y fechas. */
	public record AdminBranchResponse(UUID id, String name, String slug, String address, String city, String phone,
			String status, Instant createdAt) {

		static AdminBranchResponse from(Branch branch) {
			return new AdminBranchResponse(branch.getId(), branch.getName(), branch.getSlug(), branch.getAddress(),
					branch.getCity(), branch.getPhone(), branch.getStatus().name(), branch.getCreatedAt());
		}

	}

}
