package co.gymplatform.memberships.application;

import java.sql.Date;
import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.DashboardContributor;

/**
 * Indicadores de membresias (Diseno 08, seccion 7). La sede de un miembro es
 * la sede principal de su plan o, si no tiene, la de venta; las ventas se
 * cuentan por la sede donde se vendieron.
 */
@Component
@Order(1)
public class MembershipDashboard implements DashboardContributor {

	private final JdbcTemplate jdbc;

	public MembershipDashboard(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	@Transactional(readOnly = true)
	public Map<String, Object> metrics(DashboardScope scope) {
		Date today = Date.valueOf(scope.today());
		Object branch = scope.branchId();
		Map<String, Object> metrics = new LinkedHashMap<>();
		metrics.put("activeMembers", jdbc.queryForObject("""
				SELECT count(DISTINCT m.user_id) FROM memberships m
				JOIN member_verifications v ON v.user_id = m.user_id AND v.status = 'VERIFIED'
				WHERE m.cancelled_at IS NULL AND m.start_date <= ? AND m.end_date >= ?
				  AND (m.visits_included IS NULL OR m.visits_used < m.visits_included)
				  AND (?::uuid IS NULL OR coalesce(m.home_branch_id, m.sold_at_branch_id) = ?::uuid)""", Long.class,
				today, today, branch, branch));
		metrics.put("expiringSoon", jdbc.queryForObject("""
				SELECT count(DISTINCT m.user_id) FROM memberships m
				JOIN member_verifications v ON v.user_id = m.user_id AND v.status = 'VERIFIED'
				WHERE m.cancelled_at IS NULL AND m.start_date <= ? AND m.end_date BETWEEN ? AND ?
				  AND (?::uuid IS NULL OR coalesce(m.home_branch_id, m.sold_at_branch_id) = ?::uuid)
				  AND NOT EXISTS (SELECT 1 FROM memberships n
				                  WHERE n.user_id = m.user_id AND n.cancelled_at IS NULL AND n.start_date > m.end_date)""",
				Long.class, today, today, Date.valueOf(scope.today().plusDays(scope.expiringSoonDays() - 1L)), branch,
				branch));
		Map<String, Object> sales = jdbc.queryForMap("""
				SELECT count(*) AS sales, coalesce(sum(price_cop_snapshot), 0) AS revenue FROM memberships
				WHERE cancelled_at IS NULL AND created_at >= ? AND created_at <= ?
				  AND (?::uuid IS NULL OR sold_at_branch_id = ?::uuid)""", Timestamp.from(scope.since()),
				Timestamp.from(scope.now()), branch, branch);
		metrics.put("salesLast30Days", ((Number) sales.get("sales")).longValue());
		metrics.put("salesRevenueCopLast30Days", ((Number) sales.get("revenue")).longValue());
		return metrics;
	}

}
