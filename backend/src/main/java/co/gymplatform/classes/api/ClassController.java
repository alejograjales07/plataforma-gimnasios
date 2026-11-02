package co.gymplatform.classes.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.classes.application.ClassCatalogService;
import co.gymplatform.classes.application.ClassCatalogService.SessionView;
import co.gymplatform.identity.application.AuthenticatedUser;

/** Seccion Clases de la app de miembros. */
@RestController
public class ClassController {

	private final ClassCatalogService classCatalogService;

	public ClassController(ClassCatalogService classCatalogService) {
		this.classCatalogService = classCatalogService;
	}

	/** GET /api/v1/classes?branchId=...[&from=2026-11-09] -> 7 dias de clases de esa sede. */
	@GetMapping("/api/v1/classes")
	public List<SessionView> week(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam UUID branchId,
			@RequestParam(required = false) LocalDate from) {
		return classCatalogService.week(user.userId(), branchId, from);
	}

}
