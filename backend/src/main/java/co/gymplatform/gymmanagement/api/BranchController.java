package co.gymplatform.gymmanagement.api;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.gymmanagement.application.BranchQueryService;

/**
 * Endpoints REST de sedes. El controlador solo traduce HTTP <-> servicio:
 * no contiene reglas de negocio ni accede a repositorios.
 */
@RestController
@RequestMapping("/api/v1/branches")
public class BranchController {

	private final BranchQueryService branchQueryService;

	public BranchController(BranchQueryService branchQueryService) {
		this.branchQueryService = branchQueryService;
	}

	/** GET /api/v1/branches -> sedes activas (informacion publica). */
	@GetMapping
	public List<BranchResponse> listActiveBranches() {
		return branchQueryService.listActiveBranches().stream()
				.map(BranchResponse::from)
				.toList();
	}

	/** GET /api/v1/branches/{slug} -> una sede activa, o 404 en formato Problem Details. */
	@GetMapping("/{slug}")
	public BranchResponse getActiveBranch(@PathVariable String slug) {
		return BranchResponse.from(branchQueryService.getActiveBranchBySlug(slug));
	}

}
