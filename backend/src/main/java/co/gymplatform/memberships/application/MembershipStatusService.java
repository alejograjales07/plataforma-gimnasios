package co.gymplatform.memberships.application;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.memberships.domain.BranchAccess;
import co.gymplatform.memberships.domain.EffectiveStatus;
import co.gymplatform.memberships.domain.Membership;
import co.gymplatform.memberships.domain.MembershipStatusCalculator;
import co.gymplatform.memberships.domain.MembershipStatusCalculator.Evaluation;
import co.gymplatform.memberships.domain.VerificationStatus;
import co.gymplatform.memberships.infrastructure.MemberVerificationRepository;
import co.gymplatform.memberships.infrastructure.MembershipRepository;
import co.gymplatform.shared.error.ForbiddenException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Servicio PUBLICO del modulo memberships: ¿esta persona es un miembro activo?
 *
 * Lo usaran la comunidad y las reservas de clases (etapas siguientes) para
 * aplicar la restriccion EN EL BACKEND. "Hoy" es siempre la fecha en la zona
 * horaria del gimnasio, nunca el reloj del telefono.
 */
@Service
public class MembershipStatusService {

	private final MembershipRepository membershipRepository;
	private final MemberVerificationRepository verificationRepository;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final JsonMapper jsonMapper;
	private final Clock clock;

	public MembershipStatusService(MembershipRepository membershipRepository,
			MemberVerificationRepository verificationRepository, GymSettingsQueryService gymSettingsQueryService,
			JsonMapper jsonMapper, Clock clock) {
		this.membershipRepository = membershipRepository;
		this.verificationRepository = verificationRepository;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.jsonMapper = jsonMapper;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public EffectiveStatus statusOf(UUID userId) {
		return evaluate(userId, today()).status();
	}

	/** De esas cuentas, las que estan vinculadas (para la busqueda de la comunidad). */
	@Transactional(readOnly = true)
	public Set<UUID> verifiedAmong(Collection<UUID> userIds) {
		if (userIds.isEmpty()) {
			return Set.of();
		}
		return verificationRepository.findAllByUserIdInAndStatus(userIds, VerificationStatus.VERIFIED).stream()
				.map(v -> v.getUserId()).collect(Collectors.toSet());
	}

	@Transactional(readOnly = true)
	public boolean isVerified(UUID userId) {
		return !verifiedAmong(List.of(userId)).isEmpty();
	}

	/** Exige una cuenta vinculada en recepcion, tenga o no membresia vigente (403 MEMBER_NOT_LINKED). */
	@Transactional(readOnly = true)
	public void requireLinkedMember(UUID userId) {
		if (!isVerified(userId)) {
			throw new ForbiddenException("MEMBER_NOT_LINKED", "Cuenta sin vincular",
					"Acércate a recepción con tu documento para vincular tu cuenta y usar esta función.");
		}
	}

	/** Exige membresia vigente (403 MEMBERSHIP_REQUIRED si no). */
	@Transactional(readOnly = true)
	public void requireActiveMember(UUID userId) {
		if (!evaluate(userId, today()).isActive()) {
			throw membershipRequired("Necesitas una membresía vigente para usar esta función.");
		}
	}

	/** Exige membresia vigente que de acceso a esa sede (403 si no). */
	@Transactional(readOnly = true)
	public void requireActiveMemberAt(UUID userId, UUID branchId) {
		Evaluation evaluation = evaluate(userId, today());
		if (!evaluation.isActive()) {
			throw membershipRequired("Necesitas una membresía vigente para usar esta función.");
		}
		Access access = accessOf(evaluation.current());
		if (access.branchAccess() != BranchAccess.ALL_BRANCHES && !access.branchIds().contains(branchId)) {
			throw membershipRequired("Tu plan no incluye esta sede.");
		}
	}

	/**
	 * Para reservar una clase grupal (Diseno 07, seccion 2.2): membresia
	 * vigente HOY, cuyo plan incluya clases grupales y de acceso a la sede,
	 * y pagada (contando renovaciones) al menos hasta el dia de la clase.
	 * Se usa la COPIA del plan guardada al vender, no el plan actual.
	 */
	@Transactional(readOnly = true)
	public void requireGroupClassAccess(UUID userId, UUID branchId, LocalDate classDate) {
		requireClassAccess(userId, branchId, classDate, true);
	}

	/**
	 * Para reservar una clase PERSONALIZADA (se paga aparte, con el
	 * instructor): membresia vigente hoy, con acceso a la sede y pagada al
	 * menos hasta el dia de la clase. No exige que el plan incluya clases grupales.
	 */
	@Transactional(readOnly = true)
	public void requirePersonalClassAccess(UUID userId, UUID branchId, LocalDate classDate) {
		requireClassAccess(userId, branchId, classDate, false);
	}

	/** Igual que requireGroupClassAccess, pero responde si o no (para revisar reservas ya hechas). */
	@Transactional(readOnly = true)
	public boolean canBookGroupClass(UUID userId, UUID branchId, LocalDate classDate) {
		return hasClassAccess(userId, branchId, classDate, true);
	}

	/** Igual que requirePersonalClassAccess, pero responde si o no. */
	@Transactional(readOnly = true)
	public boolean canBookPersonalClass(UUID userId, UUID branchId, LocalDate classDate) {
		return hasClassAccess(userId, branchId, classDate, false);
	}

	private boolean hasClassAccess(UUID userId, UUID branchId, LocalDate classDate, boolean groupClass) {
		try {
			requireClassAccess(userId, branchId, classDate, groupClass);
			return true;
		}
		catch (ForbiddenException ex) {
			return false;
		}
	}

	private void requireClassAccess(UUID userId, UUID branchId, LocalDate classDate, boolean groupClass) {
		Evaluation evaluation = evaluate(userId, today());
		if (!evaluation.isActive()) {
			throw membershipRequired("Necesitas una membresía vigente para reservar clases.");
		}
		Access access = accessOf(evaluation.current());
		if (groupClass && !access.includesGroupClasses()) {
			throw new ForbiddenException("PLAN_EXCLUDES_GROUP_CLASSES", "Plan sin clases grupales",
					"Tu plan no incluye clases grupales.");
		}
		if (access.branchAccess() != BranchAccess.ALL_BRANCHES && !access.branchIds().contains(branchId)) {
			throw membershipRequired("Tu plan no incluye esta sede.");
		}
		if (evaluation.paidThrough() == null || evaluation.paidThrough().isBefore(classDate)) {
			throw new ForbiddenException("MEMBERSHIP_ENDS_BEFORE_CLASS", "Membresía por vencer",
					"Tu membresía vence antes de esta clase. Renuévala para poder reservarla.");
		}
	}

	/** Lo que ve el propio cliente en la app. */
	@Transactional(readOnly = true)
	public MyMembership describe(UUID userId) {
		LocalDate today = today();
		Evaluation evaluation = evaluate(userId, today);
		Membership current = evaluation.current();
		CurrentMembership currentView = null;
		if (current != null) {
			Access access = accessOf(current);
			Integer visitsRemaining = current.getVisitsIncluded() == null ? null
					: current.getVisitsIncluded() - current.getVisitsUsed();
			long daysLeft = Math.max(0, ChronoUnit.DAYS.between(today, current.getEndDate()) + 1);
			currentView = new CurrentMembership(current.getPlanNameSnapshot(), current.getStartDate(),
					current.getEndDate(), daysLeft, today.isAfter(current.getEndDate()), current.getVisitsIncluded(),
					visitsRemaining, access.branchAccess(), access.branchIds(), access.includesGroupClasses());
		}
		Membership next = evaluation.next();
		NextMembership nextView = next == null ? null
				: new NextMembership(next.getPlanNameSnapshot(), next.getStartDate(), next.getEndDate());
		return new MyMembership(evaluation.status(), today, currentView, nextView, evaluation.paidThrough());
	}

	private Evaluation evaluate(UUID userId, LocalDate today) {
		boolean verified = verificationRepository.findById(userId)
				.map(v -> v.getStatus() == VerificationStatus.VERIFIED).orElse(false);
		List<Membership> memberships = verified ? membershipRepository.findAllByUserIdOrderByStartDateDesc(userId)
				: List.of();
		return MembershipStatusCalculator.evaluate(verified, memberships, today, gymSettingsQueryService.graceDays());
	}

	private LocalDate today() {
		return LocalDate.now(clock.withZone(gymSettingsQueryService.gymZone()));
	}

	/** Sedes y clases segun la COPIA del plan guardada al vender (no el plan actual). */
	private Access accessOf(Membership membership) {
		JsonNode snapshot = jsonMapper.readTree(membership.getPlanSnapshot());
		BranchAccess branchAccess = BranchAccess.valueOf(snapshot.get("branchAccess").asString());
		List<UUID> branchIds = new ArrayList<>();
		if (branchAccess == BranchAccess.HOME_BRANCH && membership.getHomeBranchId() != null) {
			branchIds.add(membership.getHomeBranchId());
		}
		else if (branchAccess == BranchAccess.SELECTED_BRANCHES && snapshot.has("branchIds")) {
			snapshot.get("branchIds").forEach(id -> branchIds.add(UUID.fromString(id.asString())));
		}
		boolean classes = snapshot.has("includesGroupClasses") && snapshot.get("includesGroupClasses").asBoolean();
		return new Access(branchAccess, List.copyOf(branchIds), classes);
	}

	private static ForbiddenException membershipRequired(String detail) {
		return new ForbiddenException("MEMBERSHIP_REQUIRED", "Membresía requerida", detail);
	}

	private record Access(BranchAccess branchAccess, List<UUID> branchIds, boolean includesGroupClasses) {
	}

	/** paidThrough: ultimo dia ya pagado, contando renovaciones anticipadas. */
	public record MyMembership(EffectiveStatus status, LocalDate today, CurrentMembership current,
			NextMembership next, LocalDate paidThrough) {
	}

	/**
	 * daysLeft cuenta hoy (si vence hoy, queda 1 dia). branchIds vacio con
	 * ALL_BRANCHES significa todas las sedes.
	 */
	public record CurrentMembership(String planName, LocalDate startDate, LocalDate endDate, long daysLeft,
			boolean inGracePeriod, Integer visitsIncluded, Integer visitsRemaining, BranchAccess branchAccess,
			List<UUID> branchIds, boolean includesGroupClasses) {
	}

	public record NextMembership(String planName, LocalDate startDate, LocalDate endDate) {
	}

}
