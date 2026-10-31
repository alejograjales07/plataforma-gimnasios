package co.gymplatform.identity.application;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.Period;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.gymmanagement.application.RoleAssignmentService;
import co.gymplatform.identity.application.IdentityEmailEvents.RegistrationAttemptNotice;
import co.gymplatform.identity.domain.DataPolicyAcceptance;
import co.gymplatform.identity.domain.Profile;
import co.gymplatform.identity.domain.User;
import co.gymplatform.identity.domain.UserPrivateData;
import co.gymplatform.identity.infrastructure.DataPolicyAcceptanceRepository;
import co.gymplatform.identity.infrastructure.ProfileRepository;
import co.gymplatform.identity.infrastructure.UserPrivateDataRepository;
import co.gymplatform.identity.infrastructure.UserRepository;
import co.gymplatform.shared.audit.AuditLogService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.ratelimit.RateLimiter;

/**
 * Registro de cuentas (Diseno 01 y 04).
 *
 * Privacidad: si el correo o el documento ya existen, la respuesta es la
 * MISMA que en un registro exitoso, para que nadie pueda averiguar quien
 * tiene cuenta. La unica excepcion es el alias, que es publico.
 */
@Service
public class RegistrationService {

	private static final Logger log = LoggerFactory.getLogger(RegistrationService.class);
	private static final int ADULT_AGE = 18;

	private final UserRepository userRepository;
	private final UserPrivateDataRepository privateDataRepository;
	private final ProfileRepository profileRepository;
	private final DataPolicyAcceptanceRepository policyAcceptanceRepository;
	private final RoleAssignmentService roleAssignmentService;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final AuditLogService auditLogService;
	private final PasswordPolicy passwordPolicy;
	private final PasswordEncoder passwordEncoder;
	private final IdentityProperties properties;
	private final EmailVerificationService emailVerificationService;
	private final ApplicationEventPublisher events;
	private final RateLimiter rateLimiter;
	private final Clock clock;

	public RegistrationService(UserRepository userRepository, UserPrivateDataRepository privateDataRepository,
			ProfileRepository profileRepository, DataPolicyAcceptanceRepository policyAcceptanceRepository,
			RoleAssignmentService roleAssignmentService, GymSettingsQueryService gymSettingsQueryService,
			AuditLogService auditLogService, PasswordPolicy passwordPolicy, PasswordEncoder passwordEncoder,
			IdentityProperties properties, EmailVerificationService emailVerificationService,
			ApplicationEventPublisher events, RateLimiter rateLimiter, Clock clock) {
		this.userRepository = userRepository;
		this.privateDataRepository = privateDataRepository;
		this.profileRepository = profileRepository;
		this.policyAcceptanceRepository = policyAcceptanceRepository;
		this.roleAssignmentService = roleAssignmentService;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.auditLogService = auditLogService;
		this.passwordPolicy = passwordPolicy;
		this.passwordEncoder = passwordEncoder;
		this.properties = properties;
		this.emailVerificationService = emailVerificationService;
		this.events = events;
		this.rateLimiter = rateLimiter;
		this.clock = clock;
	}

	@Transactional
	public void register(RegistrationCommand command) {
		String email = command.email().strip().toLowerCase(Locale.ROOT);
		String alias = command.alias().strip().toLowerCase(Locale.ROOT);
		String documentNumber = command.documentNumber().strip().toUpperCase(Locale.ROOT);

		requireCurrentPolicyVersion(command.acceptedPolicyVersion());
		requireAdult(command.birthDate());
		requireAllowedAlias(alias);
		passwordPolicy.validate(command.password(), email, alias);

		// El hash se calcula SIEMPRE, antes de buscar duplicados, para que el
		// tiempo de respuesta no revele si el correo ya existia.
		String passwordHash = passwordEncoder.encode(command.password());

		if (profileRepository.existsByAlias(alias)) {
			throw new ConflictException("ALIAS_TAKEN", "Alias no disponible",
					"Ese alias ya está en uso. Elige otro.");
		}
		// Si el correo o el documento ya existen: respuesta neutra y aviso al
		// TITULAR de la cuenta existente (nunca a quien hizo el intento).
		var existingByEmail = userRepository.findByEmail(email);
		var existingByDocument = privateDataRepository
				.findByDocumentTypeAndDocumentNumber(command.documentType(), documentNumber)
				.flatMap(data -> userRepository.findById(data.getUserId()));
		var existingAccount = existingByEmail.or(() -> existingByDocument);
		if (existingAccount.isPresent()) {
			log.info("Intento de registro con correo o documento ya existentes (respuesta neutra)");
			auditLogService.record(null, "REGISTRATION_DUPLICATE_ATTEMPT", "user", existingAccount.get().getId());
			String ownerEmail = existingAccount.get().getEmail();
			// Maximo 3 avisos por hora al mismo titular, para que no se use para inundar su correo.
			if (rateLimiter.tryAcquire("duplicate-notice|" + ownerEmail, 3, Duration.ofHours(1)).isEmpty()) {
				events.publishEvent(new RegistrationAttemptNotice(ownerEmail));
			}
			return;
		}

		User user = userRepository.save(new User(email, passwordHash));
		privateDataRepository.save(new UserPrivateData(user.getId(), command.firstNames().strip(),
				command.lastNames().strip(), command.documentType(), documentNumber, command.birthDate(),
				blankToNull(command.phone())));
		profileRepository.save(new Profile(user.getId(), alias));
		policyAcceptanceRepository.save(
				new DataPolicyAcceptance(user.getId(), command.acceptedPolicyVersion(), clock.instant()));
		roleAssignmentService.grantMemberRole(user.getId());
		auditLogService.record(user.getId(), "USER_REGISTERED", "user", user.getId());
		emailVerificationService.issueAndSend(user.getId(), email);
	}

	private void requireCurrentPolicyVersion(String acceptedVersion) {
		if (!properties.dataPolicyVersion().equals(acceptedVersion)) {
			throw new BusinessRuleException("POLICY_VERSION_OUTDATED", "Política de datos desactualizada",
					"Debes aceptar la versión vigente de la política de tratamiento de datos.");
		}
	}

	private void requireAdult(LocalDate birthDate) {
		LocalDate today = LocalDate.now(clock.withZone(gymSettingsQueryService.gymZone()));
		if (birthDate.isAfter(today) || Period.between(birthDate, today).getYears() < ADULT_AGE) {
			throw new BusinessRuleException("UNDERAGE", "Registro no permitido",
					"Debes ser mayor de edad para registrarte en la aplicación.");
		}
	}

	private void requireAllowedAlias(String alias) {
		if (properties.reservedAliases().contains(alias)) {
			throw new BusinessRuleException("ALIAS_NOT_ALLOWED", "Alias no permitido",
					"Ese alias está reservado. Elige otro.");
		}
	}

	private static String blankToNull(String value) {
		return (value == null || value.isBlank()) ? null : value.strip();
	}

}
