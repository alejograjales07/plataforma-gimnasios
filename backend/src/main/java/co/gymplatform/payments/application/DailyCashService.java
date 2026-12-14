package co.gymplatform.payments.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.annotation.JsonFormat;

import co.gymplatform.gymmanagement.application.AccessControl;
import co.gymplatform.gymmanagement.application.BranchQueryService;
import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.gymmanagement.domain.Permissions;
import co.gymplatform.identity.application.MemberIdentityService;
import co.gymplatform.identity.application.MemberIdentityService.RosterName;
import co.gymplatform.shared.error.BusinessRuleException;

/**
 * Caja del dia (Diseno 10, seccion 3): los pagos de una sede en un dia del
 * gimnasio, con totales por medio de pago y por empleado, para cuadrar el
 * efectivo. Los pagos reversados se muestran, pero no suman.
 *
 * Solo personal con memberships.register en esa sede (recepcion y
 * administracion). Muestra alias y nombre del miembro, como recepcion ya los
 * ve; nunca documento ni telefono.
 */
@Service
public class DailyCashService {

	static final List<String> METHODS = List.of("CASH", "TRANSFER", "CARD", "ONLINE");

	private final JdbcTemplate jdbc;
	private final AccessControl accessControl;
	private final BranchQueryService branchQueryService;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final MemberIdentityService memberIdentityService;
	private final Clock clock;

	public DailyCashService(JdbcTemplate jdbc, AccessControl accessControl, BranchQueryService branchQueryService,
			GymSettingsQueryService gymSettingsQueryService, MemberIdentityService memberIdentityService,
			Clock clock) {
		this.jdbc = jdbc;
		this.accessControl = accessControl;
		this.branchQueryService = branchQueryService;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.memberIdentityService = memberIdentityService;
		this.clock = clock;
	}

	/** date nulo = hoy (hora del gimnasio). */
	@Transactional(readOnly = true)
	public DailyCash daily(UUID actorId, UUID branchId, LocalDate date) {
		accessControl.requireInBranch(actorId, Permissions.MEMBERSHIPS_REGISTER, branchId);
		ZoneId zone = gymSettingsQueryService.gymZone();
		LocalDate today = LocalDate.now(clock.withZone(zone));
		LocalDate day = date == null ? today : date;
		if (day.isAfter(today)) {
			throw new BusinessRuleException("DATE_IN_FUTURE", "Fecha no válida", "La caja solo se consulta hasta hoy.");
		}
		Instant from = day.atStartOfDay(zone).toInstant();
		Instant to = day.plusDays(1).atStartOfDay(zone).toInstant();

		List<Row> rows = jdbc.query("""
				SELECT p.id, p.paid_at, p.user_id, p.method, p.amount_cop, p.reference, p.received_by, p.status,
				       m.plan_name_snapshot
				FROM payments p JOIN memberships m ON m.id = p.membership_id
				WHERE p.branch_id = ? AND p.paid_at >= ? AND p.paid_at < ?
				ORDER BY p.paid_at, p.id""",
				(rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getTimestamp("paid_at").toInstant(),
						rs.getObject("user_id", UUID.class), rs.getString("method"), rs.getLong("amount_cop"),
						rs.getString("reference"), rs.getObject("received_by", UUID.class), rs.getString("status"),
						rs.getString("plan_name_snapshot")),
				branchId, Timestamp.from(from), Timestamp.from(to));

		Set<UUID> people = new HashSet<>();
		rows.forEach(r -> {
			people.add(r.userId());
			if (r.receivedBy() != null) {
				people.add(r.receivedBy());
			}
		});
		Map<UUID, RosterName> names = memberIdentityService.rosterNamesOf(people);

		Map<String, Long> totals = new LinkedHashMap<>();
		METHODS.forEach(m -> totals.put(m, 0L));
		Map<UUID, long[]> perEmployee = new LinkedHashMap<>();
		long total = 0;
		int completed = 0;
		int reversed = 0;
		List<PaymentLine> items = new ArrayList<>();
		for (Row r : rows) {
			boolean valid = "COMPLETED".equals(r.status());
			if (valid) {
				completed++;
				total += r.amountCop();
				totals.merge(r.method(), r.amountCop(), Long::sum);
				if (r.receivedBy() != null) {
					long[] acc = perEmployee.computeIfAbsent(r.receivedBy(), k -> new long[2]);
					acc[0]++;
					acc[1] += r.amountCop();
				}
			}
			else {
				reversed++;
			}
			RosterName member = names.get(r.userId());
			RosterName staff = r.receivedBy() == null ? null : names.get(r.receivedBy());
			items.add(new PaymentLine(r.id(), r.paidAt(), LocalTime.ofInstant(r.paidAt(), zone),
					member == null ? null : member.alias(), member == null ? null : member.fullName(), r.planName(),
					r.method(), r.amountCop(), r.reference(), staff == null ? null : staff.alias(), r.status()));
		}
		List<EmployeeTotal> byEmployee = perEmployee.entrySet().stream().map(e -> {
			RosterName staff = names.get(e.getKey());
			return new EmployeeTotal(staff == null ? null : staff.alias(), staff == null ? null : staff.fullName(),
					(int) e.getValue()[0], e.getValue()[1]);
		}).toList();
		String branchName = branchQueryService.summariesOf(List.of(branchId)).stream().findFirst()
				.map(BranchQueryService.BranchSummary::name).orElse(null);
		return new DailyCash(branchId, branchName, day, totals, total, completed, reversed, byEmployee, items);
	}

	private record Row(UUID id, Instant paidAt, UUID userId, String method, long amountCop, String reference,
			UUID receivedBy, String status, String planName) {
	}

	/** payments: pagos que suman; reversed: anulados ese dia (se listan, no suman). */
	public record DailyCash(UUID branchId, String branchName, LocalDate date, Map<String, Long> totalsByMethod,
			long totalCop, int payments, int reversed, List<EmployeeTotal> byEmployee, List<PaymentLine> items) {
	}

	public record EmployeeTotal(String alias, String fullName, int payments, long totalCop) {
	}

	public record PaymentLine(UUID id, Instant paidAt, @JsonFormat(pattern = "HH:mm") LocalTime time,
			String memberAlias, String memberName, String planName, String method, long amountCop, String reference,
			String receivedByAlias, String status) {
	}

}
