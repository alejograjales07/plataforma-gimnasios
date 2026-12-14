package co.gymplatform.memberships.api;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.identity.application.AuthenticatedUser;
import co.gymplatform.memberships.application.PlanAdminService;
import co.gymplatform.memberships.application.PlanView;
import co.gymplatform.memberships.domain.BranchAccess;
import co.gymplatform.memberships.domain.DurationUnit;
import co.gymplatform.memberships.domain.PlanTerms;
import co.gymplatform.memberships.domain.PlanType;

/** Panel de planes. El permiso (plans.manage) lo exige el servicio. */
@RestController
@RequestMapping("/api/v1/admin/plans")
public class PlanAdminController {

	private final PlanAdminService planAdminService;

	public PlanAdminController(PlanAdminService planAdminService) {
		this.planAdminService = planAdminService;
	}

	/** GET /api/v1/admin/plans -> todos los planes, tambien los inactivos. */
	@GetMapping
	public List<PlanView> list(@AuthenticationPrincipal AuthenticatedUser user) {
		return planAdminService.listAll(user.userId());
	}

	/** POST /api/v1/admin/plans -> crea un plan (201). */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public PlanView create(@AuthenticationPrincipal AuthenticatedUser user,
			@Valid @RequestBody CreatePlanRequest request) {
		return planAdminService.create(user.userId(), request.code(), request.planType(), request.terms().toTerms());
	}

	/** PUT /api/v1/admin/plans/{id} -> reemplaza las condiciones editables. */
	@PutMapping("/{id}")
	public PlanView update(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@Valid @RequestBody PlanTermsRequest request) {
		return planAdminService.update(user.userId(), id, request.toTerms());
	}

	@PostMapping("/{id}/deactivate")
	public PlanView deactivate(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		return planAdminService.changeStatus(user.userId(), id, false);
	}

	@PostMapping("/{id}/activate")
	public PlanView activate(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		return planAdminService.changeStatus(user.userId(), id, true);
	}

	/** PUT /api/v1/admin/plans/{id}/online-sale {"enabled": true} -> se vende (o no) en linea. */
	@PutMapping("/{id}/online-sale")
	public PlanView onlineSale(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@Valid @RequestBody OnlineSaleRequest request) {
		return planAdminService.changeOnlineSale(user.userId(), id, request.enabled());
	}

	public record OnlineSaleRequest(@NotNull(message = "Indica si se vende en línea") Boolean enabled) {
	}

	/**
	 * Crear = codigo + tipo (no cambian despues) + condiciones editables.
	 * Las condiciones van "aplanadas" en el mismo JSON.
	 */
	public record CreatePlanRequest(
			@NotBlank(message = "El código es obligatorio")
			@Size(max = 40, message = "El código es demasiado largo")
			@Pattern(regexp = "^[A-Z0-9]+(_[A-Z0-9]+)*$",
					message = "El código solo admite MAYÚSCULAS, números y guion bajo (por ejemplo: PLAN_ULTRA)")
			String code,

			@NotNull(message = "El tipo de plan es obligatorio")
			PlanType planType,

			@NotBlank(message = "El nombre es obligatorio")
			@Size(max = 80, message = "El nombre es demasiado largo")
			String name,

			@Size(max = 1000, message = "La descripción es demasiado larga")
			String description,

			@NotNull(message = "La unidad de duración es obligatoria")
			DurationUnit durationUnit,

			@NotNull(message = "La duración es obligatoria")
			Integer durationValue,

			Integer visitsIncluded,

			@NotNull(message = "El acceso a sedes es obligatorio")
			BranchAccess branchAccess,

			Set<UUID> branchIds,

			Boolean includesGroupClasses,

			@NotNull(message = "El precio es obligatorio")
			@Min(value = 0, message = "El precio no puede ser negativo")
			@Max(value = 100_000_000, message = "El precio es demasiado alto")
			Long priceCop,

			@Min(value = 0, message = "El orden no puede ser negativo")
			@Max(value = 1000, message = "El orden es demasiado alto")
			Integer sortOrder) {

		PlanTermsRequest terms() {
			return new PlanTermsRequest(name, description, durationUnit, durationValue, visitsIncluded, branchAccess,
					branchIds, includesGroupClasses, priceCop, sortOrder);
		}

	}

	/** Condiciones editables (PUT reemplaza todas). */
	public record PlanTermsRequest(
			@NotBlank(message = "El nombre es obligatorio")
			@Size(max = 80, message = "El nombre es demasiado largo")
			String name,

			@Size(max = 1000, message = "La descripción es demasiado larga")
			String description,

			@NotNull(message = "La unidad de duración es obligatoria")
			DurationUnit durationUnit,

			@NotNull(message = "La duración es obligatoria")
			Integer durationValue,

			Integer visitsIncluded,

			@NotNull(message = "El acceso a sedes es obligatorio")
			BranchAccess branchAccess,

			Set<UUID> branchIds,

			Boolean includesGroupClasses,

			@NotNull(message = "El precio es obligatorio")
			@Min(value = 0, message = "El precio no puede ser negativo")
			@Max(value = 100_000_000, message = "El precio es demasiado alto")
			Long priceCop,

			@Min(value = 0, message = "El orden no puede ser negativo")
			@Max(value = 1000, message = "El orden es demasiado alto")
			Integer sortOrder) {

		PlanTerms toTerms() {
			return new PlanTerms(name, description, durationUnit, durationValue, visitsIncluded, branchAccess,
					branchIds, Boolean.TRUE.equals(includesGroupClasses), priceCop,
					sortOrder == null ? 0 : sortOrder);
		}

	}

}
