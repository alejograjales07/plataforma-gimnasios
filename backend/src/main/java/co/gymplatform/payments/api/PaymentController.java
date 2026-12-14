package co.gymplatform.payments.api;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.identity.application.AuthenticatedUser;
import co.gymplatform.payments.application.DailyCashService;
import co.gymplatform.payments.application.DailyCashService.DailyCash;

/** Pagos para el personal del gimnasio. */
@RestController
public class PaymentController {

	private final DailyCashService dailyCashService;

	public PaymentController(DailyCashService dailyCashService) {
		this.dailyCashService = dailyCashService;
	}

	/** GET /api/v1/staff/payments/daily?branchId=...[&date=2026-12-14] -> caja del dia de una sede. */
	@GetMapping("/api/v1/staff/payments/daily")
	public DailyCash daily(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam UUID branchId,
			@RequestParam(required = false) LocalDate date) {
		return dailyCashService.daily(user.userId(), branchId, date);
	}

}
