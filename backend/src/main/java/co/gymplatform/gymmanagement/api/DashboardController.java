package co.gymplatform.gymmanagement.api;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.gymmanagement.application.DashboardService;
import co.gymplatform.gymmanagement.application.DashboardService.Dashboard;
import co.gymplatform.identity.application.AuthenticatedUser;

/** Tablero de indicadores del gimnasio o de una sede. */
@RestController
public class DashboardController {

	private final DashboardService dashboardService;

	public DashboardController(DashboardService dashboardService) {
		this.dashboardService = dashboardService;
	}

	/**
	 * GET /api/v1/admin/dashboard[?branchId=...] -> indicadores de los ultimos 30 dias.
	 * Claves de "metrics": activeMembers, expiringSoon, salesLast30Days, salesRevenueCopLast30Days,
	 * classOccupancyPercent, classAttendancePercent, topClasses, personalClassesCompleted, approvedInstructors.
	 */
	@GetMapping("/api/v1/admin/dashboard")
	public Dashboard dashboard(@AuthenticationPrincipal AuthenticatedUser user,
			@RequestParam(required = false) UUID branchId) {
		return dashboardService.dashboard(user.userId(), branchId);
	}

}
