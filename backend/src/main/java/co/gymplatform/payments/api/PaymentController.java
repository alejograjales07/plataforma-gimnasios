package co.gymplatform.payments.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.identity.application.AuthenticatedUser;
import co.gymplatform.payments.application.DailyCashService;
import co.gymplatform.payments.application.DailyCashService.DailyCash;
import co.gymplatform.payments.application.OnlineOrderReviewService;
import co.gymplatform.payments.application.OnlineOrderReviewService.StaffOrderLine;

/** Pagos para el personal del gimnasio. */
@RestController
public class PaymentController {

	private final DailyCashService dailyCashService;
	private final OnlineOrderReviewService reviewService;

	public PaymentController(DailyCashService dailyCashService, OnlineOrderReviewService reviewService) {
		this.dailyCashService = dailyCashService;
		this.reviewService = reviewService;
	}

	/**
	 * GET /api/v1/staff/payments/online-orders?branchId=...[&status=ERROR]
	 * -> ultimas 100 compras en linea de una sede (para revisar problemas).
	 */
	@GetMapping("/api/v1/staff/payments/online-orders")
	public List<StaffOrderLine> onlineOrders(@AuthenticationPrincipal AuthenticatedUser user,
			@RequestParam UUID branchId, @RequestParam(required = false) String status) {
		return reviewService.list(user.userId(), branchId, status);
	}

	/** GET /api/v1/staff/payments/daily?branchId=...[&date=2026-12-14] -> caja del dia de una sede. */
	@GetMapping("/api/v1/staff/payments/daily")
	public DailyCash daily(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam UUID branchId,
			@RequestParam(required = false) LocalDate date) {
		return dailyCashService.daily(user.userId(), branchId, date);
	}

}
