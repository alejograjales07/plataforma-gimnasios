package co.gymplatform.memberships.api;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.memberships.application.PlanCatalogService;
import co.gymplatform.memberships.application.PlanCatalogService.PublicPlan;

/** Catalogo publico de planes (no requiere sesion). */
@RestController
@RequestMapping("/api/v1/plans")
public class PlanController {

	private final PlanCatalogService planCatalogService;

	public PlanController(PlanCatalogService planCatalogService) {
		this.planCatalogService = planCatalogService;
	}

	/** GET /api/v1/plans -> planes activos. */
	@GetMapping
	public List<PublicPlan> list() {
		return planCatalogService.listActivePlans();
	}

}
