package co.gymplatform.payments.application;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.AccessControl;
import co.gymplatform.gymmanagement.domain.Permissions;
import co.gymplatform.identity.application.MemberIdentityService;
import co.gymplatform.identity.application.MemberIdentityService.RosterName;
import co.gymplatform.shared.error.BusinessRuleException;

/**
 * Compras en linea de una sede para el personal (Diseno 10, seccion 4): sirve
 * para atender a quien dice "pague y no se activo" y para ver ordenes con
 * error de monto. Mismo permiso que la caja del dia. Alias y nombre del
 * miembro; nunca documento ni datos de tarjeta (no los tenemos).
 */
@Service
public class OnlineOrderReviewService {

	static final Set<String> STATUSES = Set.of("PENDING", "APPROVED", "DECLINED", "EXPIRED", "CANCELLED", "ERROR");

	private final JdbcTemplate jdbc;
	private final AccessControl accessControl;
	private final MemberIdentityService memberIdentityService;

	public OnlineOrderReviewService(JdbcTemplate jdbc, AccessControl accessControl,
			MemberIdentityService memberIdentityService) {
		this.jdbc = jdbc;
		this.accessControl = accessControl;
		this.memberIdentityService = memberIdentityService;
	}

	/** status nulo = todos. Las 100 mas recientes. */
	@Transactional(readOnly = true)
	public List<StaffOrderLine> list(UUID actorId, UUID branchId, String status) {
		accessControl.requireInBranch(actorId, Permissions.MEMBERSHIPS_REGISTER, branchId);
		String filter = status == null || status.isBlank() ? null : status.trim().toUpperCase();
		if (filter != null && !STATUSES.contains(filter)) {
			throw new BusinessRuleException("INVALID_STATUS", "Estado no válido",
					"Usa PENDING, APPROVED, DECLINED, EXPIRED, CANCELLED o ERROR.");
		}
		List<Row> rows = jdbc.query("""
				SELECT id, user_id, plan_name_snapshot, amount_cop, gateway, status, gateway_reference, membership_id,
				       failure_reason, created_at, completed_at
				FROM payment_orders
				WHERE branch_id = ? AND (?::varchar IS NULL OR status = ?)
				ORDER BY created_at DESC LIMIT 100""",
				(rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class),
						rs.getString("plan_name_snapshot"), rs.getLong("amount_cop"), rs.getString("gateway"),
						rs.getString("status"), rs.getString("gateway_reference"),
						rs.getObject("membership_id", UUID.class), rs.getString("failure_reason"),
						rs.getTimestamp("created_at").toInstant(),
						rs.getTimestamp("completed_at") == null ? null : rs.getTimestamp("completed_at").toInstant()),
				branchId, filter, filter);
		Set<UUID> people = new HashSet<>();
		rows.forEach(r -> people.add(r.userId()));
		Map<UUID, RosterName> names = memberIdentityService.rosterNamesOf(people);
		return rows.stream().map(r -> {
			RosterName member = names.get(r.userId());
			return new StaffOrderLine(r.id(), member == null ? null : member.alias(),
					member == null ? null : member.fullName(), r.planName(), r.amountCop(), r.gateway(), r.status(),
					r.gatewayReference(), r.membershipId(), r.failureReason(), r.createdAt(), r.completedAt());
		}).toList();
	}

	private record Row(UUID id, UUID userId, String planName, long amountCop, String gateway, String status,
			String gatewayReference, UUID membershipId, String failureReason, Instant createdAt,
			Instant completedAt) {
	}

	public record StaffOrderLine(UUID id, String memberAlias, String memberName, String planName, long amountCop,
			String gateway, String status, String gatewayReference, UUID membershipId, String failureReason,
			Instant createdAt, Instant completedAt) {
	}

}
