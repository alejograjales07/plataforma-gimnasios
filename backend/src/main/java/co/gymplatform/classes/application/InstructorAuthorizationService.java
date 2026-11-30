package co.gymplatform.classes.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.AccessControl;
import co.gymplatform.gymmanagement.application.BranchQueryService;
import co.gymplatform.gymmanagement.application.BranchQueryService.BranchSummary;
import co.gymplatform.gymmanagement.application.RoleAssignmentService;
import co.gymplatform.gymmanagement.domain.Permissions;
import co.gymplatform.identity.application.MemberIdentityService;
import co.gymplatform.identity.application.MemberIdentityService.MemberCandidate;
import co.gymplatform.identity.application.MemberIdentityService.RosterName;
import co.gymplatform.shared.audit.AuditLogService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.error.ForbiddenException;
import co.gymplatform.shared.error.ResourceNotFoundException;

/**
 * Autorizacion de instructores por sede (Diseno 07, seccion 3). Todo con
 * instructors.authorize EN LA SEDE (administrador de sede o general):
 * - Alta directa de un instructor INTERNO (queda aprobado).
 * - Aprobar o rechazar (con motivo) las solicitudes de externos.
 * - Revocar (con motivo): quita el rol en la sede, cancela sus franjas y
 *   clases personalizadas futuras alli y lo retira de las clases grupales
 *   futuras (quedan "sin instructor" para asignar un reemplazo).
 * Nadie decide sobre si mismo. Todo queda auditado.
 */
@Service
public class InstructorAuthorizationService {

	private static final String SELECT_VIEW = """
			SELECT a.id, a.instructor_user_id, a.branch_id, a.status, a.requested_at, a.decided_at, a.reason,
			       p.instructor_type, p.display_name, p.specialties, p.professional_bio
			FROM instructor_authorizations a JOIN instructor_profiles p ON p.user_id = a.instructor_user_id
			""";

	private final JdbcTemplate jdbc;
	private final AccessControl accessControl;
	private final BranchQueryService branchQueryService;
	private final RoleAssignmentService roleAssignmentService;
	private final MemberIdentityService memberIdentityService;
	private final AuditLogService auditLogService;
	private final PersonalClassNotifier personalClassNotifier;
	private final Clock clock;

	/** Lo que lee el miembro cuando se cancela su clase porque el instructor fue retirado. */
	static final String REVOKED_MEMBER_REASON = "El instructor ya no está disponible en esta sede.";

	public InstructorAuthorizationService(JdbcTemplate jdbc, AccessControl accessControl,
			BranchQueryService branchQueryService, RoleAssignmentService roleAssignmentService,
			MemberIdentityService memberIdentityService, AuditLogService auditLogService,
			PersonalClassNotifier personalClassNotifier, Clock clock) {
		this.jdbc = jdbc;
		this.accessControl = accessControl;
		this.branchQueryService = branchQueryService;
		this.roleAssignmentService = roleAssignmentService;
		this.memberIdentityService = memberIdentityService;
		this.auditLogService = auditLogService;
		this.personalClassNotifier = personalClassNotifier;
		this.clock = clock;
	}

	// ---------------------------------------------------------- alta interna

	/** Da de alta (aprobado) a un instructor del gimnasio, buscado por correo o alias exactos. */
	@Transactional
	public AuthorizationView createInternal(UUID actorId, String emailOrAlias, UUID branchId, InstructorProfileText text) {
		accessControl.requireInBranch(actorId, Permissions.INSTRUCTORS_AUTHORIZE, branchId);
		requireActiveBranch(branchId);
		MemberCandidate account = memberIdentityService.findCandidate(emailOrAlias)
				.filter(MemberCandidate::accountActive)
				.orElseThrow(() -> new ResourceNotFoundException("ACCOUNT_NOT_FOUND", "Cuenta no encontrada",
						"No hay una cuenta activa con ese correo o alias."));
		UUID instructorId = account.userId();
		requireNotSelf(actorId, instructorId);
		Instant now = clock.instant();
		// El gimnasio lo contrata: su perfil queda INTERNO (si era externo, cambia).
		jdbc.update("""
				INSERT INTO instructor_profiles (user_id, instructor_type, display_name, specialties, professional_bio,
				                                 created_at, updated_at)
				VALUES (?, 'INTERNAL', ?, ?, ?, ?, ?)
				ON CONFLICT (user_id) DO UPDATE SET instructor_type = 'INTERNAL',
				    display_name = coalesce(EXCLUDED.display_name, instructor_profiles.display_name),
				    specialties = coalesce(EXCLUDED.specialties, instructor_profiles.specialties),
				    professional_bio = coalesce(EXCLUDED.professional_bio, instructor_profiles.professional_bio),
				    updated_at = EXCLUDED.updated_at""", instructorId, text.displayName(), text.specialties(),
				text.bio(), Timestamp.from(now), Timestamp.from(now));

		List<Map<String, Object>> open = jdbc.queryForList("""
				SELECT id, status FROM instructor_authorizations
				WHERE instructor_user_id = ? AND branch_id = ? AND status IN ('PENDING', 'APPROVED') FOR UPDATE""",
				instructorId, branchId);
		UUID authorizationId;
		if (open.isEmpty()) {
			authorizationId = jdbc.queryForObject("""
					INSERT INTO instructor_authorizations (instructor_user_id, branch_id, status, requested_at,
					                                       decided_by, decided_at, created_at, updated_at)
					VALUES (?, ?, 'APPROVED', ?, ?, ?, ?, ?) RETURNING id""", UUID.class, instructorId, branchId,
					Timestamp.from(now), actorId, Timestamp.from(now), Timestamp.from(now), Timestamp.from(now));
		}
		else if ("APPROVED".equals(open.get(0).get("status"))) {
			throw new ConflictException("INSTRUCTOR_ALREADY_APPROVED", "Ya aprobado",
					"Esa persona ya es instructor aprobado en esta sede.");
		}
		else {
			// Tenia una solicitud pendiente: el alta la aprueba.
			authorizationId = (UUID) open.get(0).get("id");
			markDecided(authorizationId, "APPROVED", actorId, null, now);
		}
		roleAssignmentService.grantInstructorRole(instructorId, branchId, actorId);
		auditLogService.record(actorId, "INSTRUCTOR_CREATED", "instructor_authorization", authorizationId, branchId,
				null, Map.of("instructorType", "INTERNAL"));
		AuthorizationView view = get(authorizationId);
		personalClassNotifier.instructorApproved(instructorId, authorizationId, view.branchName());
		return view;
	}

	// ------------------------------------------------------------ decisiones

	/** Solicitudes de una sede (por defecto, las pendientes), de la mas antigua a la mas nueva. */
	@Transactional(readOnly = true)
	public List<AuthorizationView> list(UUID actorId, UUID branchId, String status) {
		accessControl.requireInBranch(actorId, Permissions.INSTRUCTORS_AUTHORIZE, branchId);
		String wanted = status == null ? "PENDING" : status;
		if (!List.of("PENDING", "APPROVED", "REJECTED", "REVOKED").contains(wanted)) {
			throw new BusinessRuleException("STATUS_INVALID", "Estado no válido",
					"Usa PENDING, APPROVED, REJECTED o REVOKED.");
		}
		return enrich(jdbc.query(SELECT_VIEW + " WHERE a.branch_id = ? AND a.status = ? ORDER BY a.requested_at, a.id",
				ROW, branchId, wanted));
	}

	@Transactional
	public AuthorizationView approve(UUID actorId, UUID authorizationId) {
		Map<String, Object> row = lockForDecision(actorId, authorizationId, "PENDING");
		UUID instructorId = (UUID) row.get("instructor_user_id");
		UUID branchId = (UUID) row.get("branch_id");
		requireActiveBranch(branchId);
		markDecided(authorizationId, "APPROVED", actorId, null, clock.instant());
		roleAssignmentService.grantInstructorRole(instructorId, branchId, actorId);
		auditLogService.record(actorId, "INSTRUCTOR_APPROVED", "instructor_authorization", authorizationId, branchId,
				Map.of("status", "PENDING"), Map.of("status", "APPROVED"));
		AuthorizationView view = get(authorizationId);
		personalClassNotifier.instructorApproved(instructorId, authorizationId, view.branchName());
		return view;
	}

	@Transactional
	public AuthorizationView reject(UUID actorId, UUID authorizationId, String reason) {
		Map<String, Object> row = lockForDecision(actorId, authorizationId, "PENDING");
		String cleanReason = ClassSessionAdminService.requireReason(reason);
		markDecided(authorizationId, "REJECTED", actorId, cleanReason, clock.instant());
		auditLogService.record(actorId, "INSTRUCTOR_REJECTED", "instructor_authorization", authorizationId,
				(UUID) row.get("branch_id"), Map.of("status", "PENDING"),
				Map.of("status", "REJECTED", "reason", cleanReason));
		AuthorizationView view = get(authorizationId);
		personalClassNotifier.instructorRejected((UUID) row.get("instructor_user_id"), authorizationId,
				view.branchName(), cleanReason);
		return view;
	}

	@Transactional
	public Revocation revoke(UUID actorId, UUID authorizationId, String reason) {
		Map<String, Object> row = lockForDecision(actorId, authorizationId, "APPROVED");
		String cleanReason = ClassSessionAdminService.requireReason(reason);
		UUID instructorId = (UUID) row.get("instructor_user_id");
		UUID branchId = (UUID) row.get("branch_id");
		Instant now = clock.instant();
		Timestamp ts = Timestamp.from(now);

		markDecided(authorizationId, "REVOKED", actorId, cleanReason, now);
		roleAssignmentService.revokeInstructorRole(instructorId, branchId, actorId);

		// Clases personalizadas futuras en esa sede: se cancelan las reservas y las franjas.
		List<UUID> cancelledBookings = jdbc.queryForList("""
				UPDATE personal_bookings
				SET status = 'CANCELLED_BY_GYM', cancelled_at = ?, cancelled_by = ?, cancellation_reason = ?, updated_at = ?
				WHERE status IN ('REQUESTED', 'CONFIRMED')
				  AND slot_id IN (SELECT id FROM instructor_slots
				                  WHERE instructor_user_id = ? AND branch_id = ? AND starts_at > ?)
				RETURNING id""", UUID.class, ts, actorId, cleanReason, ts, instructorId, branchId, ts);
		int bookings = cancelledBookings.size();
		// Al miembro no se le cuenta el motivo interno del retiro.
		cancelledBookings.forEach(id -> personalClassNotifier.cancelledByGym(id, REVOKED_MEMBER_REASON, false));
		int slots = jdbc.update("""
				UPDATE instructor_slots SET status = 'CANCELLED', cancelled_at = ?, cancellation_reason = ?, updated_at = ?
				WHERE instructor_user_id = ? AND branch_id = ? AND status <> 'CANCELLED' AND starts_at > ?""", ts,
				cleanReason, ts, instructorId, branchId, ts);
		// Clases grupales futuras en esa sede: siguen, pero sin instructor asignado.
		int sessions = jdbc.update("""
				UPDATE class_sessions SET instructor_user_id = NULL, updated_at = ?
				WHERE instructor_user_id = ? AND branch_id = ? AND status = 'SCHEDULED' AND starts_at > ?""", ts,
				instructorId, branchId, ts);
		jdbc.update("""
				UPDATE class_schedules SET instructor_user_id = NULL, updated_at = ?
				WHERE instructor_user_id = ? AND branch_id = ? AND status = 'ACTIVE'""", ts, instructorId, branchId);

		Map<String, Object> after = new LinkedHashMap<>();
		after.put("status", "REVOKED");
		after.put("reason", cleanReason);
		after.put("cancelledPersonalBookings", bookings);
		after.put("cancelledSlots", slots);
		after.put("groupSessionsWithoutInstructor", sessions);
		auditLogService.record(actorId, "INSTRUCTOR_REVOKED", "instructor_authorization", authorizationId, branchId,
				Map.of("status", "APPROVED"), after);
		AuthorizationView view = get(authorizationId);
		personalClassNotifier.instructorRevoked(instructorId, authorizationId, view.branchName(), cleanReason,
				bookings);
		return new Revocation(view, bookings, slots, sessions);
	}

	// ---------------------------------------------------------------- ayudas

	/** Bloquea la autorizacion, exige el permiso en su sede, que no sea propia y el estado esperado. */
	private Map<String, Object> lockForDecision(UUID actorId, UUID authorizationId, String expectedStatus) {
		List<Map<String, Object>> found = jdbc.queryForList(
				"SELECT instructor_user_id, branch_id, status FROM instructor_authorizations WHERE id = ? FOR UPDATE",
				authorizationId);
		if (found.isEmpty()) {
			throw new ResourceNotFoundException("AUTHORIZATION_NOT_FOUND", "Solicitud no encontrada",
					"No existe una solicitud con ese identificador.");
		}
		Map<String, Object> row = found.get(0);
		accessControl.requireInBranch(actorId, Permissions.INSTRUCTORS_AUTHORIZE, (UUID) row.get("branch_id"));
		requireNotSelf(actorId, (UUID) row.get("instructor_user_id"));
		if (!expectedStatus.equals(row.get("status"))) {
			throw "PENDING".equals(expectedStatus)
					? new ConflictException("AUTHORIZATION_NOT_PENDING", "Solicitud ya decidida",
							"Esa solicitud ya fue aprobada, rechazada o revocada.")
					: new ConflictException("AUTHORIZATION_NOT_APPROVED", "No está aprobado",
							"Solo se revoca una autorización vigente.");
		}
		return row;
	}

	private void markDecided(UUID authorizationId, String status, UUID actorId, String reason, Instant now) {
		jdbc.update("""
				UPDATE instructor_authorizations SET status = ?, decided_by = ?, decided_at = ?, reason = ?, updated_at = ?
				WHERE id = ?""", status, actorId, Timestamp.from(now), reason, Timestamp.from(now), authorizationId);
	}

	private static void requireNotSelf(UUID actorId, UUID instructorId) {
		if (actorId.equals(instructorId)) {
			throw new ForbiddenException("CANNOT_DECIDE_OWN", "No sobre ti mismo",
					"Otra persona del gimnasio debe decidir sobre tu autorización como instructor.");
		}
	}

	private void requireActiveBranch(UUID branchId) {
		List<BranchSummary> branch = branchQueryService.summariesOf(List.of(branchId));
		if (branch.isEmpty() || !branch.get(0).active()) {
			throw new BusinessRuleException("BRANCH_INACTIVE", "Sede no válida", "La sede no existe o está inactiva.");
		}
	}

	private AuthorizationView get(UUID authorizationId) {
		return enrich(jdbc.query(SELECT_VIEW + " WHERE a.id = ?", ROW, authorizationId)).get(0);
	}

	private List<AuthorizationView> enrich(List<AuthorizationView> rows) {
		Map<UUID, String> branches = branchQueryService
				.summariesOf(rows.stream().map(AuthorizationView::branchId).distinct().toList()).stream()
				.collect(Collectors.toMap(BranchSummary::id, BranchSummary::name));
		Map<UUID, RosterName> names = memberIdentityService
				.rosterNamesOf(rows.stream().map(AuthorizationView::instructorUserId).distinct().toList());
		return rows.stream().map(r -> {
			RosterName name = names.get(r.instructorUserId());
			return r.with(branches.get(r.branchId()), name == null ? null : name.alias(),
					name == null ? null : name.fullName());
		}).toList();
	}

	private static final RowMapper<AuthorizationView> ROW = (rs, i) -> new AuthorizationView(
			rs.getObject("id", UUID.class), rs.getObject("instructor_user_id", UUID.class), null, null,
			rs.getString("instructor_type"), rs.getString("display_name"), rs.getString("specialties"),
			rs.getString("professional_bio"), rs.getObject("branch_id", UUID.class), null, rs.getString("status"),
			rs.getTimestamp("requested_at").toInstant(),
			rs.getTimestamp("decided_at") == null ? null : rs.getTimestamp("decided_at").toInstant(),
			rs.getString("reason"));

	/** Textos del perfil (ya validados por InstructorProfileService.text). Cualquiera puede ser nulo. */
	public record InstructorProfileText(String displayName, String specialties, String bio) {
	}

	/**
	 * Vista del panel. instructorUserId sirve para asignarlo a una clase
	 * (solo lo ve el personal). Nunca documento, telefono ni correo.
	 */
	public record AuthorizationView(UUID id, UUID instructorUserId, String alias, String fullName,
			String instructorType, String displayName, String specialties, String bio, UUID branchId,
			String branchName, String status, Instant requestedAt, Instant decidedAt, String reason) {

		AuthorizationView with(String branch, String aliasValue, String name) {
			return new AuthorizationView(id, instructorUserId, aliasValue, name, instructorType, displayName,
					specialties, bio, branchId, branch, status, requestedAt, decidedAt, reason);
		}

	}

	public record Revocation(AuthorizationView authorization, int cancelledPersonalBookings, int cancelledSlots,
			int groupSessionsWithoutInstructor) {
	}

}
