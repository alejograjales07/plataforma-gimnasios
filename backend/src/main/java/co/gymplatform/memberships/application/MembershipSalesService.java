package co.gymplatform.memberships.application;

import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.AccessControl;
import co.gymplatform.gymmanagement.application.BranchQueryService;
import co.gymplatform.gymmanagement.application.BranchQueryService.BranchSummary;
import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.gymmanagement.domain.Permissions;
import co.gymplatform.memberships.domain.BranchAccess;
import co.gymplatform.memberships.domain.Membership;
import co.gymplatform.memberships.domain.MembershipCalendar;
import co.gymplatform.memberships.domain.MembershipPlan;
import co.gymplatform.memberships.domain.PaymentMethod;
import co.gymplatform.memberships.domain.PlanType;
import co.gymplatform.memberships.domain.VerificationStatus;
import co.gymplatform.memberships.infrastructure.MemberVerificationRepository;
import co.gymplatform.memberships.infrastructure.MembershipPlanRepository;
import co.gymplatform.memberships.infrastructure.MembershipRepository;
import co.gymplatform.notifications.application.Notifier;
import co.gymplatform.shared.audit.AuditLogService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.error.ResourceNotFoundException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Venta de membresias en recepcion, anulaciones e historial (Diseno 03).
 *
 * Fechas (confirmadas con el gimnasio):
 * - Empieza HOY (zona del gimnasio, nunca el reloj del telefono).
 * - Si el cliente aun tiene dias pagados, la nueva empieza al dia siguiente
 *   del ultimo dia cubierto: un pago anticipado no pierde dias.
 * - Vence segun MembershipCalendar (mes calendario o dias contando el de compra).
 *
 * Cargar una membresia que el cliente YA tenia (fecha de inicio pasada o
 * entradas ya usadas) es una correccion manual: exige ademas el permiso
 * "memberships.manual_adjust" y queda marcada en la auditoria.
 */
@Service
public class MembershipSalesService {

	/** Rango permitido para una fecha de inicio cargada a mano. */
	static final int MAX_DAYS_IN_PAST = 366;
	static final int MAX_DAYS_IN_FUTURE = 31;

	private final MembershipRepository membershipRepository;
	private final MembershipPlanRepository planRepository;
	private final MemberVerificationRepository verificationRepository;
	private final BranchQueryService branchQueryService;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final AccessControl accessControl;
	private final AuditLogService auditLogService;
	private final JsonMapper jsonMapper;
	private final ApplicationEventPublisher events;
	private final Notifier notifier;
	private final Clock clock;

	public MembershipSalesService(MembershipRepository membershipRepository, MembershipPlanRepository planRepository,
			MemberVerificationRepository verificationRepository, BranchQueryService branchQueryService,
			GymSettingsQueryService gymSettingsQueryService, AccessControl accessControl,
			AuditLogService auditLogService, JsonMapper jsonMapper, ApplicationEventPublisher events, Notifier notifier,
			Clock clock) {
		this.membershipRepository = membershipRepository;
		this.planRepository = planRepository;
		this.verificationRepository = verificationRepository;
		this.branchQueryService = branchQueryService;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.accessControl = accessControl;
		this.auditLogService = auditLogService;
		this.jsonMapper = jsonMapper;
		this.events = events;
		this.notifier = notifier;
		this.clock = clock;
	}

	@Transactional
	public MembershipView register(UUID actorId, Sale sale) {
		UUID branchId = sale.branchId();
		accessControl.requireInBranch(actorId, Permissions.MEMBERSHIPS_REGISTER, branchId);
		boolean manual = sale.startDate() != null || sale.visitsUsed() != null;
		if (manual) {
			accessControl.requireInBranch(actorId, Permissions.MEMBERSHIPS_MANUAL_ADJUST, branchId);
		}
		requireActiveBranch(branchId, "BRANCH_INACTIVE", "La sede de venta no existe o está inactiva.");
		String reference = blankToNull(sale.paymentReference());
		if (!manual) {
			requirePayment(sale.paymentMethod(), reference);
		}
		if (actorId.equals(sale.userId())) {
			throw new BusinessRuleException("SELF_REGISTRATION", "Venta a uno mismo",
					"Nadie registra membresías a su propia cuenta: debe hacerlo otra persona del gimnasio.");
		}
		boolean verified = verificationRepository.findById(sale.userId())
				.map(v -> v.getStatus() == VerificationStatus.VERIFIED).orElse(false);
		if (!verified) {
			throw new BusinessRuleException("MEMBER_NOT_VERIFIED", "Cuenta sin vincular",
					"Primero vincula la cuenta con el documento físico de la persona.");
		}
		MembershipPlan plan = planRepository.findById(sale.planId()).orElseThrow(() -> new ResourceNotFoundException(
				"PLAN_NOT_FOUND", "Plan no encontrado", "No existe un plan con ese identificador."));
		if (!plan.isActive()) {
			throw new BusinessRuleException("PLAN_INACTIVE", "Plan inactivo", "Ese plan ya no se vende.");
		}

		UUID homeBranchId = resolveHomeBranch(plan, sale.homeBranchId(), branchId);
		int visitsUsed = resolveVisitsUsed(plan, sale.visitsUsed());
		LocalDate today = LocalDate.now(clock.withZone(gymSettingsQueryService.gymZone()));
		LocalDate start = sale.startDate() != null ? validateManualStart(sale.startDate(), today)
				: nextStartDate(sale.userId(), today);
		LocalDate end = MembershipCalendar.endDate(start, plan.getDurationUnit(), plan.getDurationValue());
		if (membershipRepository.existsOverlap(sale.userId(), start, end)) {
			throw overlap();
		}

		Membership membership;
		try {
			membership = membershipRepository.saveAndFlush(Membership.soldAtReception(sale.userId(), plan,
					jsonMapper.writeValueAsString(plan.describe()), branchId, homeBranchId, start, visitsUsed,
					reference, actorId));
		}
		catch (DataIntegrityViolationException ex) {
			// Otra venta para el mismo cliente en el mismo instante (restriccion m_no_overlap).
			throw overlap();
		}
		Map<String, Object> after = new LinkedHashMap<>();
		after.put("userId", sale.userId());
		after.put("planCode", plan.getCode());
		after.put("priceCop", plan.getPriceCop());
		after.put("startDate", start.toString());
		after.put("endDate", end.toString());
		after.put("visitsUsed", visitsUsed);
		after.put("manual", manual);
		after.put("paymentMethod", manual ? null : sale.paymentMethod().name());
		auditLogService.record(actorId, "MEMBERSHIP_REGISTERED", "membership", membership.getId(), branchId, null,
				after);
		if (!manual) {
			// El modulo de pagos lo anota en la caja del dia, en esta misma transaccion.
			events.publishEvent(new MembershipRegisteredEvent(membership.getId(), sale.userId(), branchId,
					plan.getPriceCop(), sale.paymentMethod(), reference, actorId, clock.instant()));
		}
		notifier.notify(MembershipNotices.registered(membership));
		return MembershipView.from(membership);
	}

	/** Anular (error de registro o devolucion). Nunca se borra. */
	@Transactional
	public MembershipView cancel(UUID actorId, UUID membershipId, String reason) {
		Membership membership = membershipRepository.findById(membershipId).orElseThrow(
				() -> new ResourceNotFoundException("MEMBERSHIP_NOT_FOUND", "Membresía no encontrada",
						"No existe una membresía con ese identificador."));
		if (membership.getSoldAtBranchId() == null) {
			accessControl.requireGlobal(actorId, Permissions.MEMBERSHIPS_MANUAL_ADJUST);
		}
		else {
			accessControl.requireInBranch(actorId, Permissions.MEMBERSHIPS_MANUAL_ADJUST,
					membership.getSoldAtBranchId());
		}
		if (membership.isCancelled()) {
			throw new ConflictException("MEMBERSHIP_ALREADY_CANCELLED", "Ya anulada", "Esa membresía ya estaba anulada.");
		}
		String cleanReason = blankToNull(reason);
		if (cleanReason == null) {
			throw new BusinessRuleException("REASON_REQUIRED", "Falta el motivo", "Indica el motivo de la anulación.");
		}
		membership.cancel(actorId, clock.instant(), cleanReason);
		auditLogService.record(actorId, "MEMBERSHIP_CANCELLED", "membership", membership.getId(),
				membership.getSoldAtBranchId(),
				Map.of("startDate", membership.getStartDate().toString(), "endDate",
						membership.getEndDate().toString()),
				Map.of("reason", cleanReason));
		// Otros modulos (clases) cancelan lo que esta membresia ya no cubre.
		events.publishEvent(new MembershipCancelledEvent(membership.getId(), membership.getUserId(), actorId,
				cleanReason));
		notifier.notify(MembershipNotices.cancelled(membership));
		return MembershipView.from(membership);
	}

	/** Historial completo de un cliente, para recepcion. */
	@Transactional(readOnly = true)
	public List<MembershipView> history(UUID actorId, UUID branchId, UUID userId) {
		accessControl.requireInBranch(actorId, Permissions.MEMBERSHIPS_REGISTER, branchId);
		return membershipRepository.findAllByUserIdOrderByStartDateDesc(userId).stream().map(MembershipView::from)
				.toList();
	}

	/** Hoy, o el dia siguiente al ultimo dia ya pagado (no se pierden dias). */
	private LocalDate nextStartDate(UUID userId, LocalDate today) {
		LocalDate lastCovered = membershipRepository.findLastCoveredDay(userId);
		return lastCovered != null && !lastCovered.isBefore(today) ? lastCovered.plusDays(1) : today;
	}

	private static LocalDate validateManualStart(LocalDate start, LocalDate today) {
		if (start.isBefore(today.minusDays(MAX_DAYS_IN_PAST)) || start.isAfter(today.plusDays(MAX_DAYS_IN_FUTURE))) {
			throw new BusinessRuleException("INVALID_START_DATE", "Fecha de inicio no válida",
					"La fecha de inicio debe estar entre un año atrás y un mes adelante.");
		}
		return start;
	}

	private UUID resolveHomeBranch(MembershipPlan plan, UUID requested, UUID saleBranch) {
		if (plan.getBranchAccess() != BranchAccess.HOME_BRANCH) {
			if (requested != null) {
				throw new BusinessRuleException("HOME_BRANCH_NOT_ALLOWED", "Sede no aplica",
						"Este plan no se limita a una sede del cliente.");
			}
			return null;
		}
		UUID home = requested != null ? requested : saleBranch;
		requireActiveBranch(home, "INVALID_HOME_BRANCH", "La sede del cliente no existe o está inactiva.");
		return home;
	}

	private static int resolveVisitsUsed(MembershipPlan plan, Integer requested) {
		if (plan.getPlanType() != PlanType.VISIT_PACK) {
			if (requested != null) {
				throw new BusinessRuleException("INVALID_VISITS_USED", "Entradas no aplican",
						"Solo las ticketeras tienen entradas.");
			}
			return 0;
		}
		int used = requested == null ? 0 : requested;
		if (used < 0 || used >= plan.getVisitsIncluded()) {
			throw new BusinessRuleException("INVALID_VISITS_USED", "Entradas usadas no válidas",
					"Las entradas ya usadas deben estar entre 0 y " + (plan.getVisitsIncluded() - 1) + ".");
		}
		return used;
	}

	private void requireActiveBranch(UUID branchId, String code, String detail) {
		List<BranchSummary> branch = branchQueryService.summariesOf(List.of(branchId));
		if (branch.isEmpty() || !branch.get(0).active()) {
			throw new BusinessRuleException(code, "Sede no válida", detail);
		}
	}

	private static ConflictException overlap() {
		return new ConflictException("MEMBERSHIP_OVERLAP", "Fechas cruzadas",
				"El cliente ya tiene una membresía en esas fechas.");
	}

	/** Medio de pago obligatorio; una transferencia necesita el numero del comprobante. */
	private static void requirePayment(PaymentMethod method, String reference) {
		if (method == null) {
			throw new BusinessRuleException("PAYMENT_METHOD_REQUIRED", "Falta el medio de pago",
					"Indica cómo pagó el cliente: efectivo, transferencia o datáfono.");
		}
		if (method == PaymentMethod.TRANSFER && reference == null) {
			throw new BusinessRuleException("PAYMENT_REFERENCE_REQUIRED", "Falta el comprobante",
					"Escribe el número del comprobante de la transferencia.");
		}
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}

	/**
	 * Datos de una venta en recepcion. startDate y visitsUsed solo para cargar
	 * una existente (entonces no se pide medio de pago ni se anota en la caja).
	 */
	public record Sale(UUID branchId, UUID userId, UUID planId, UUID homeBranchId, PaymentMethod paymentMethod,
			String paymentReference, LocalDate startDate, Integer visitsUsed) {
	}

}
