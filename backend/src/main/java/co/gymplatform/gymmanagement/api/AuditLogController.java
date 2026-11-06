package co.gymplatform.gymmanagement.api;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.gymmanagement.application.AuditQueryService;
import co.gymplatform.gymmanagement.application.AuditQueryService.AuditFilter;
import co.gymplatform.gymmanagement.application.AuditQueryService.AuditPage;
import co.gymplatform.identity.application.AuthenticatedUser;

/** Consulta de la auditoria (solo el administrador general). */
@RestController
public class AuditLogController {

	private final AuditQueryService auditQueryService;

	public AuditLogController(AuditQueryService auditQueryService) {
		this.auditQueryService = auditQueryService;
	}

	/**
	 * GET /api/v1/admin/audit-logs?from=2026-11-01&to=2026-11-05&action=&entityType=&branchId=&actor=&page=0&size=20
	 * Todos los filtros son opcionales; por defecto, los ultimos 7 dias.
	 */
	@GetMapping("/api/v1/admin/audit-logs")
	public AuditPage search(@AuthenticationPrincipal AuthenticatedUser user,
			@RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
			@RequestParam(required = false) String action, @RequestParam(required = false) String entityType,
			@RequestParam(required = false) UUID branchId, @RequestParam(required = false) String actor,
			@RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
		return auditQueryService.search(user.userId(),
				new AuditFilter(from, to, action, entityType, branchId, actor, page, size));
	}

}
