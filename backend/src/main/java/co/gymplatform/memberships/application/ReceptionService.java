package co.gymplatform.memberships.application;

import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.AccessControl;
import co.gymplatform.gymmanagement.application.AuthorizationQueryService;
import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.gymmanagement.domain.Permissions;
import co.gymplatform.identity.application.MemberIdentityService;
import co.gymplatform.identity.application.MemberIdentityService.RosterName;
import co.gymplatform.memberships.application.MemberActivityProvider.MemberActivity;
import co.gymplatform.memberships.application.MembershipStatusService.MyMembership;
import co.gymplatform.shared.audit.AuditLogService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ResourceNotFoundException;

/**
 * Herramientas de recepcion (Diseno 08, seccion 5).
 *
 * - Por vencer: miembros de la sede cuya membresia vigente vence pronto y
 *   que NO tienen renovacion ya pagada (para avisarles mientras llegan las
 *   notificaciones de la Etapa 10). Permiso memberships.register en la sede.
 *   El telefono solo si quien consulta tiene members.private.read alli.
 * - Ficha de un miembro: datos de contacto, vinculacion, membresia y su
 *   actividad en clases. Permiso members.private.read en la sede. Cada
 *   consulta queda auditada (son datos personales, Ley 1581).
 * Nunca se devuelve el documento de identidad.
 */
@Service
public class ReceptionService {

	static final int MAX_DAYS = 60;
	static final int MAX_ROWS = 200;

	private final JdbcTemplate jdbc;
	private final AccessControl accessControl;
	private final AuthorizationQueryService authorizationQueryService;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final MemberIdentityService memberIdentityService;
	private final MembershipStatusService membershipStatusService;
	private final ObjectProvider<MemberActivityProvider> activityProviders;
	private final AuditLogService auditLogService;
	private final Clock clock;

	public ReceptionService(JdbcTemplate jdbc, AccessControl accessControl,
			AuthorizationQueryService authorizationQueryService, GymSettingsQueryService gymSettingsQueryService,
			MemberIdentityService memberIdentityService, MembershipStatusService membershipStatusService,
			ObjectProvider<MemberActivityProvider> activityProviders, AuditLogService auditLogService, Clock clock) {
		this.jdbc = jdbc;
		this.accessControl = accessControl;
		this.authorizationQueryService = authorizationQueryService;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.memberIdentityService = memberIdentityService;
		this.membershipStatusService = membershipStatusService;
		this.activityProviders = activityProviders;
		this.auditLogService = auditLogService;
		this.clock = clock;
	}

	/**
	 * Por vencer en la sede (sede principal del plan o, si no tiene, la de
	 * venta), del que vence primero al ultimo. days nulo = el de la configuracion.
	 */
	@Transactional(readOnly = true)
	public List<ExpiringMember> expiring(UUID actorId, UUID branchId, Integer days) {
		accessControl.requireInBranch(actorId, Permissions.MEMBERSHIPS_REGISTER, branchId);
		int window = days == null ? gymSettingsQueryService.rules().expiringSoonDays() : days;
		if (window < 1 || window > MAX_DAYS) {
			throw new BusinessRuleException("DAYS_OUT_OF_RANGE", "Rango no válido",
					"Consulta entre 1 y " + MAX_DAYS + " días.");
		}
		LocalDate today = LocalDate.now(clock.withZone(gymSettingsQueryService.gymZone()));
		List<Map<String, Object>> rows = jdbc.queryForList("""
				SELECT m.user_id, m.plan_name_snapshot, m.end_date, m.visits_included, m.visits_used
				FROM memberships m
				JOIN member_verifications v ON v.user_id = m.user_id AND v.status = 'VERIFIED'
				WHERE m.cancelled_at IS NULL
				  AND m.start_date <= ? AND m.end_date BETWEEN ? AND ?
				  AND coalesce(m.home_branch_id, m.sold_at_branch_id) = ?
				  AND NOT EXISTS (SELECT 1 FROM memberships n
				                  WHERE n.user_id = m.user_id AND n.cancelled_at IS NULL AND n.start_date > m.end_date)
				ORDER BY m.end_date, m.user_id
				LIMIT ?""", Date.valueOf(today), Date.valueOf(today), Date.valueOf(today.plusDays(window - 1L)),
				branchId, MAX_ROWS);
		List<UUID> ids = rows.stream().map(r -> (UUID) r.get("user_id")).toList();
		Map<UUID, RosterName> names = memberIdentityService.rosterNamesOf(ids);
		boolean canSeePhones = authorizationQueryService.hasPermission(actorId, Permissions.MEMBERS_PRIVATE_READ,
				branchId);
		Map<UUID, String> phones = canSeePhones ? memberIdentityService.phonesOf(ids) : Map.of();
		return rows.stream().map(r -> {
			UUID id = (UUID) r.get("user_id");
			RosterName name = names.get(id);
			LocalDate end = ((Date) r.get("end_date")).toLocalDate();
			Integer included = r.get("visits_included") == null ? null : ((Number) r.get("visits_included")).intValue();
			Integer visitsLeft = included == null ? null : included - ((Number) r.get("visits_used")).intValue();
			return new ExpiringMember(id, name == null ? null : name.alias(), name == null ? null : name.fullName(),
					phones.get(id), (String) r.get("plan_name_snapshot"), end,
					ChronoUnit.DAYS.between(today, end) + 1, visitsLeft);
		}).toList();
	}

	/** Ficha de trabajo de un miembro. Auditada. */
	@Transactional
	public MemberSummary summary(UUID actorId, UUID branchId, UUID userId) {
		accessControl.requireInBranch(actorId, Permissions.MEMBERS_PRIVATE_READ, branchId);
		RosterName name = memberIdentityService.rosterNamesOf(List.of(userId)).get(userId);
		if (name == null) {
			throw new ResourceNotFoundException("MEMBER_NOT_FOUND", "Miembro no encontrado",
					"No existe una persona registrada con ese identificador.");
		}
		List<String> verification = jdbc.queryForList("SELECT status FROM member_verifications WHERE user_id = ?",
				String.class, userId);
		MyMembership membership = membershipStatusService.describe(userId);
		MemberActivity activity = activityProviders.orderedStream().findFirst().map(p -> p.activityOf(userId))
				.orElse(MemberActivity.EMPTY);
		auditLogService.record(actorId, "MEMBER_SUMMARY_VIEWED", "user", userId, branchId, null, null);
		return new MemberSummary(userId, name.alias(), name.fullName(),
				memberIdentityService.phonesOf(List.of(userId)).get(userId),
				verification.isEmpty() ? "PENDING" : verification.get(0), membership, activity);
	}

	/**
	 * Un miembro por vencer. daysLeft cuenta hoy (si vence hoy, queda 1 dia).
	 * visitsLeft: entradas que le quedan (solo ticketeras). phone: nulo si no
	 * lo registro o si quien consulta no puede ver datos privados.
	 */
	public record ExpiringMember(UUID userId, String alias, String fullName, String phone, String planName,
			LocalDate endDate, long daysLeft, Integer visitsLeft) {
	}

	/** Ficha para recepcion. Nunca incluye el documento de identidad. */
	public record MemberSummary(UUID userId, String alias, String fullName, String phone, String verificationStatus,
			MyMembership membership, MemberActivity activity) {
	}

}
