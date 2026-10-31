package co.gymplatform.memberships.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import co.gymplatform.memberships.domain.Membership;
import co.gymplatform.memberships.domain.MembershipOrigin;

/** Una membresia vista por recepcion (sin el JSON interno del snapshot). */
public record MembershipView(UUID id, UUID userId, UUID planId, String planName, long priceCop, LocalDate startDate,
		LocalDate endDate, Integer visitsIncluded, int visitsUsed, UUID homeBranchId, UUID soldAtBranchId,
		MembershipOrigin origin, String paymentReference, boolean cancelled, String cancellationReason,
		Instant createdAt) {

	static MembershipView from(Membership m) {
		return new MembershipView(m.getId(), m.getUserId(), m.getPlanId(), m.getPlanNameSnapshot(),
				m.getPriceCopSnapshot(), m.getStartDate(), m.getEndDate(), m.getVisitsIncluded(), m.getVisitsUsed(),
				m.getHomeBranchId(), m.getSoldAtBranchId(), m.getOrigin(), m.getPaymentReference(), m.isCancelled(),
				m.getCancellationReason(), m.getCreatedAt());
	}

}
