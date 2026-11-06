package co.gymplatform.gymmanagement.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.BranchQueryService.BranchSummary;
import co.gymplatform.gymmanagement.application.DashboardContributor.DashboardScope;
import co.gymplatform.gymmanagement.domain.Permissions;
import co.gymplatform.shared.error.ResourceNotFoundException;

/**
 * Tablero de indicadores (Diseno 08, seccion 7). Permiso reports.read:
 * - con sede: el administrador de ESA sede o el general;
 * - sin sede (todo el gimnasio): solo con alcance global.
 * Ventana: los ultimos 30 dias. Solo conteos, sin datos de personas.
 */
@Service
public class DashboardService {

	static final Duration WINDOW = Duration.ofDays(30);

	private final AccessControl accessControl;
	private final BranchQueryService branchQueryService;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final ObjectProvider<DashboardContributor> contributors;
	private final Clock clock;

	public DashboardService(AccessControl accessControl, BranchQueryService branchQueryService,
			GymSettingsQueryService gymSettingsQueryService, ObjectProvider<DashboardContributor> contributors,
			Clock clock) {
		this.accessControl = accessControl;
		this.branchQueryService = branchQueryService;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.contributors = contributors;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public Dashboard dashboard(UUID actorId, UUID branchId) {
		String branchName = null;
		if (branchId == null) {
			accessControl.requireGlobal(actorId, Permissions.REPORTS_READ);
		}
		else {
			accessControl.requireInBranch(actorId, Permissions.REPORTS_READ, branchId);
			List<BranchSummary> branch = branchQueryService.summariesOf(List.of(branchId));
			if (branch.isEmpty()) {
				throw new ResourceNotFoundException("BRANCH_NOT_FOUND", "Sede no encontrada",
						"No existe una sede con ese identificador.");
			}
			branchName = branch.get(0).name();
		}
		ZoneId zone = gymSettingsQueryService.gymZone();
		Instant now = clock.instant();
		DashboardScope scope = new DashboardScope(branchId, now.minus(WINDOW), now, LocalDate.ofInstant(now, zone),
				gymSettingsQueryService.rules().expiringSoonDays());
		Map<String, Object> metrics = new LinkedHashMap<>();
		contributors.orderedStream().forEach(c -> metrics.putAll(c.metrics(scope)));
		return new Dashboard(branchId, branchName, LocalDate.ofInstant(scope.since(), zone), scope.today(), metrics);
	}

	/** branchId/branchName nulos = todo el gimnasio. from/to: ventana de 30 dias (dias del gimnasio). */
	public record Dashboard(UUID branchId, String branchName, LocalDate from, LocalDate to,
			Map<String, Object> metrics) {
	}

}
