package co.gymplatform.memberships.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.AccessControl;
import co.gymplatform.gymmanagement.application.BranchQueryService;
import co.gymplatform.gymmanagement.application.BranchQueryService.BranchSummary;
import co.gymplatform.gymmanagement.domain.Permissions;
import co.gymplatform.identity.application.AccountQueryService;
import co.gymplatform.identity.application.AccountQueryService.AccountSummary;
import co.gymplatform.identity.application.MemberIdentityService;
import co.gymplatform.identity.application.MemberIdentityService.MemberCandidate;
import co.gymplatform.identity.domain.DocumentType;
import co.gymplatform.memberships.domain.EffectiveStatus;
import co.gymplatform.memberships.domain.MemberVerification;
import co.gymplatform.memberships.domain.VerificationStatus;
import co.gymplatform.memberships.infrastructure.MemberVerificationRepository;
import co.gymplatform.shared.audit.AuditLogService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.error.ResourceNotFoundException;
import co.gymplatform.shared.error.TooManyRequestsException;
import co.gymplatform.shared.ratelimit.RateLimiter;

/**
 * Vinculacion presencial: recepcion confirma, con el documento FISICO, que
 * una cuenta de la app pertenece a un cliente real (Diseno 03, seccion 8).
 *
 * - Exige "members.link" (y "members.private.read" para ver nombres) en la
 *   sede donde se atiende: recepcion de otra sede no puede.
 * - Nunca se vincula automaticamente ni por coincidencia de cedula: siempre
 *   decide una persona del gimnasio, y nunca sobre su propia cuenta.
 * - Cada busqueda (que muestra nombres) y cada decision quedan auditadas.
 */
@Service
public class MemberLinkService {

	private static final Logger log = LoggerFactory.getLogger(MemberLinkService.class);

	/**
	 * Busquedas por empleado y por hora. Alcanza para una recepcion con mucho
	 * movimiento, pero impide que una cuenta de personal comprometida pruebe
	 * miles de correos para saber quien es cliente.
	 */
	static final int LOOKUPS_PER_HOUR = 120;

	private final MemberVerificationRepository verificationRepository;
	private final MemberIdentityService memberIdentityService;
	private final AccountQueryService accountQueryService;
	private final BranchQueryService branchQueryService;
	private final AccessControl accessControl;
	private final AuditLogService auditLogService;
	private final Clock clock;
	private final MembershipStatusService membershipStatusService;
	private final RateLimiter rateLimiter;

	public MemberLinkService(MemberVerificationRepository verificationRepository,
			MemberIdentityService memberIdentityService, AccountQueryService accountQueryService,
			BranchQueryService branchQueryService, AccessControl accessControl, AuditLogService auditLogService,
			Clock clock, MembershipStatusService membershipStatusService, RateLimiter rateLimiter) {
		this.verificationRepository = verificationRepository;
		this.memberIdentityService = memberIdentityService;
		this.accountQueryService = accountQueryService;
		this.branchQueryService = branchQueryService;
		this.accessControl = accessControl;
		this.auditLogService = auditLogService;
		this.clock = clock;
		this.membershipStatusService = membershipStatusService;
		this.rateLimiter = rateLimiter;
	}

	/** Recepcion busca la cuenta por correo o alias exactos. */
	@Transactional
	public LinkCandidate lookup(UUID actorId, UUID branchId, String emailOrAlias) {
		requireStaffInBranch(actorId, branchId);
		if (rateLimiter.tryAcquire("member-lookup|" + actorId, LOOKUPS_PER_HOUR, Duration.ofHours(1)).isPresent()) {
			log.warn("Limite de busquedas de clientes superado por el empleado {}", actorId);
			throw new TooManyRequestsException("Hiciste demasiadas búsquedas en la última hora. Intenta más tarde.");
		}
		MemberCandidate candidate = memberIdentityService.findCandidate(emailOrAlias)
				.orElseThrow(MemberLinkService::memberNotFound);
		auditLogService.record(actorId, "MEMBER_LOOKUP", "user", candidate.userId(), branchId, null, null);
		return new LinkCandidate(candidate.userId(), candidate.alias(), candidate.accountActive(),
				candidate.firstNames(), candidate.lastNames(), candidate.documentType(),
				candidate.documentLastDigits(), statusOf(candidate.userId()),
				membershipStatusService.statusOf(candidate.userId()));
	}

	@Transactional
	public VerificationView decide(UUID actorId, UUID branchId, UUID userId, Decision decision) {
		requireStaffInBranch(actorId, branchId);
		if (actorId.equals(userId)) {
			throw new BusinessRuleException("SELF_VERIFICATION", "Vinculación propia",
					"Nadie puede vincular su propia cuenta: debe hacerlo otra persona del gimnasio.");
		}
		AccountSummary account = accountQueryService.findById(userId).orElseThrow(MemberLinkService::memberNotFound);
		if (!account.active()) {
			throw new BusinessRuleException("ACCOUNT_NOT_ACTIVE", "Cuenta no activa",
					"La persona debe verificar su correo antes de vincular la cuenta.");
		}
		String notes = blankToNull(decision.notes());
		String externalId = blankToNull(decision.externalClientId());
		if (decision.status() == VerificationStatus.VERIFIED) {
			if (decision.documentType() == null || blankToNull(decision.documentNumber()) == null) {
				throw new BusinessRuleException("DOCUMENT_REQUIRED", "Falta el documento",
						"Para vincular, digita el tipo y número del documento físico que presenta la persona.");
			}
			if (!memberIdentityService.documentMatches(userId, decision.documentType(), decision.documentNumber())) {
				// Sin datos del documento en el registro: solo quien intento y sobre que cuenta.
				log.warn("Vinculacion rechazada: el documento no coincide (empleado {}, cuenta {})", actorId, userId);
				throw new BusinessRuleException("DOCUMENT_MISMATCH", "El documento no coincide",
						"El documento presentado no coincide con el registrado en la cuenta. No se vinculó.");
			}
		}
		else if (decision.status() == VerificationStatus.REJECTED) {
			if (notes == null) {
				throw new BusinessRuleException("NOTES_REQUIRED", "Falta el motivo",
						"Indica el motivo del rechazo.");
			}
		}
		else {
			throw new BusinessRuleException("INVALID_DECISION", "Decisión no válida",
					"La decisión debe ser VERIFIED o REJECTED.");
		}
		if (externalId != null && verificationRepository.existsByExternalClientIdAndUserIdNot(externalId, userId)) {
			throw new ConflictException("EXTERNAL_ID_TAKEN", "Identificador en uso",
					"Ese identificador del sistema del gimnasio ya está asociado a otra cuenta.");
		}

		MemberVerification verification = verificationRepository.findById(userId)
				.orElseGet(() -> new MemberVerification(userId));
		VerificationStatus previous = verification.getStatus() == null ? VerificationStatus.PENDING
				: verification.getStatus();
		Instant now = clock.instant();
		verification.decide(decision.status(), actorId, branchId, now, externalId, notes);
		verificationRepository.save(verification);

		Map<String, Object> after = new HashMap<>();
		after.put("status", decision.status().name());
		after.put("externalClientId", externalId);
		auditLogService.record(actorId,
				decision.status() == VerificationStatus.VERIFIED ? "MEMBER_VERIFIED" : "MEMBER_REJECTED", "user",
				userId, branchId, Map.of("status", previous.name()), after);
		return new VerificationView(decision.status(), now);
	}

	/** Lo que ve el propio cliente: estado y fecha. Nunca las notas internas. */
	@Transactional(readOnly = true)
	public VerificationView myStatus(UUID userId) {
		return verificationRepository.findById(userId)
				.map(v -> new VerificationView(v.getStatus(), v.getReviewedAt()))
				.orElse(new VerificationView(VerificationStatus.PENDING, null));
	}

	private VerificationStatus statusOf(UUID userId) {
		return verificationRepository.findById(userId).map(MemberVerification::getStatus)
				.orElse(VerificationStatus.PENDING);
	}

	private void requireStaffInBranch(UUID actorId, UUID branchId) {
		accessControl.requireInBranch(actorId, Permissions.MEMBERS_LINK, branchId);
		accessControl.requireInBranch(actorId, Permissions.MEMBERS_PRIVATE_READ, branchId);
		List<BranchSummary> branch = branchQueryService.summariesOf(List.of(branchId));
		if (branch.isEmpty() || !branch.get(0).active()) {
			throw new BusinessRuleException("BRANCH_INACTIVE", "Sede no válida",
					"La sede indicada no existe o está inactiva.");
		}
	}

	private static ResourceNotFoundException memberNotFound() {
		return new ResourceNotFoundException("MEMBER_NOT_FOUND", "Cuenta no encontrada",
				"No hay una cuenta con ese correo o alias exacto.");
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}

	/** Datos de la decision que envia recepcion. */
	public record Decision(VerificationStatus status, DocumentType documentType, String documentNumber,
			String externalClientId, String notes) {

		/** Nunca imprimir el numero de documento en registros. */
		@Override
		public String toString() {
			return "Decision[status=" + status + "]";
		}

	}

	/** Lo que ve recepcion al buscar: nunca el numero de documento completo. */
	public record LinkCandidate(UUID userId, String alias, boolean accountActive, String firstNames,
			String lastNames, DocumentType documentType, String documentLastDigits,
			VerificationStatus verificationStatus, EffectiveStatus membershipStatus) {
	}

	public record VerificationView(VerificationStatus status, Instant reviewedAt) {
	}

}
