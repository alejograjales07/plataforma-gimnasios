package co.gymplatform.identity.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.identity.application.IdentityEmailEvents.PasswordChangedNotice;
import co.gymplatform.identity.application.IdentityEmailEvents.PasswordResetRequested;
import co.gymplatform.identity.domain.OneTimeToken;
import co.gymplatform.identity.domain.Profile;
import co.gymplatform.identity.domain.SessionRevocationReason;
import co.gymplatform.identity.domain.TokenPurpose;
import co.gymplatform.identity.domain.User;
import co.gymplatform.identity.domain.UserSession;
import co.gymplatform.identity.domain.UserStatus;
import co.gymplatform.identity.infrastructure.OneTimeTokenRepository;
import co.gymplatform.identity.infrastructure.ProfileRepository;
import co.gymplatform.identity.infrastructure.UserRepository;
import co.gymplatform.identity.infrastructure.UserSessionRepository;
import co.gymplatform.shared.audit.AuditLogService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.ratelimit.RateLimiter;

/**
 * Recuperacion y cambio de contrasena (Diseno 04, secciones 3.4 y 4).
 * En ambos casos: se aplica la politica de contrasenas, se cierran las
 * demas sesiones, se audita y se avisa por correo al titular.
 */
@Service
public class PasswordService {

	private final UserRepository userRepository;
	private final ProfileRepository profileRepository;
	private final OneTimeTokenRepository tokenRepository;
	private final UserSessionRepository sessionRepository;
	private final PasswordPolicy passwordPolicy;
	private final PasswordEncoder passwordEncoder;
	private final AuditLogService auditLogService;
	private final ApplicationEventPublisher events;
	private final IdentityProperties properties;
	private final RateLimiter rateLimiter;
	private final Clock clock;

	public PasswordService(UserRepository userRepository, ProfileRepository profileRepository,
			OneTimeTokenRepository tokenRepository, UserSessionRepository sessionRepository,
			PasswordPolicy passwordPolicy, PasswordEncoder passwordEncoder, AuditLogService auditLogService,
			ApplicationEventPublisher events, IdentityProperties properties, RateLimiter rateLimiter, Clock clock) {
		this.userRepository = userRepository;
		this.profileRepository = profileRepository;
		this.tokenRepository = tokenRepository;
		this.sessionRepository = sessionRepository;
		this.passwordPolicy = passwordPolicy;
		this.passwordEncoder = passwordEncoder;
		this.auditLogService = auditLogService;
		this.events = events;
		this.properties = properties;
		this.rateLimiter = rateLimiter;
		this.clock = clock;
	}

	/** "Olvide mi contrasena". La respuesta es la misma exista o no la cuenta. */
	@Transactional
	public void requestReset(String email) {
		String normalized = email.strip().toLowerCase(Locale.ROOT);
		// Maximo 3 correos de recuperacion por hora a una misma direccion, para que
		// nadie pueda inundar el buzon de otra persona. La respuesta sigue siendo neutra.
		if (rateLimiter.tryAcquire("forgot-email|" + normalized, 3, Duration.ofHours(1)).isPresent()) {
			return;
		}
		userRepository.findByEmail(normalized)
				.filter(user -> user.getStatus() == UserStatus.ACTIVE)
				.ifPresent(user -> {
					Instant now = clock.instant();
					tokenRepository.invalidatePending(user.getId(), TokenPurpose.PASSWORD_RESET, now);
					String rawToken = SecureTokens.newToken();
					tokenRepository.save(new OneTimeToken(user.getId(), TokenPurpose.PASSWORD_RESET,
							SecureTokens.sha256Hex(rawToken), now, now.plus(properties.passwordResetTtl())));
					events.publishEvent(new PasswordResetRequested(user.getEmail(), rawToken));
				});
	}

	/**
	 * Restablece la contrasena con el token del correo. Si la contrasena nueva
	 * no cumple la politica, la transaccion se deshace y el token sigue sirviendo.
	 */
	@Transactional
	public void reset(String rawToken, String newPassword) {
		Instant now = clock.instant();
		OneTimeToken token = tokenRepository
				.findByTokenHashAndPurpose(SecureTokens.sha256Hex(rawToken), TokenPurpose.PASSWORD_RESET)
				.filter(t -> t.isUsable(now))
				.orElseThrow(PasswordService::invalidToken);
		User user = userRepository.findById(token.getUserId())
				.filter(u -> u.getStatus() == UserStatus.ACTIVE)
				.orElseThrow(PasswordService::invalidToken);

		applyNewPassword(user, newPassword);
		token.markUsed(now);
		// Quien restablece por correo puede no tener ninguna sesion: se cierran TODAS.
		sessionRepository.revokeAll(user.getId(), SessionRevocationReason.PASSWORD_CHANGED, now);
		auditLogService.record(user.getId(), "PASSWORD_RESET", "user", user.getId());
		events.publishEvent(new PasswordChangedNotice(user.getEmail()));
	}

	/** Cambio de contrasena con sesion iniciada: exige la contrasena actual. */
	@Transactional
	public void change(AuthenticatedUser principal, String currentPassword, String newPassword) {
		Instant now = clock.instant();
		User user = userRepository.findById(principal.userId()).orElseThrow(PasswordService::invalidToken);
		if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
			throw new BusinessRuleException("CURRENT_PASSWORD_INCORRECT", "Contraseña actual incorrecta",
					"La contraseña actual no es correcta.");
		}
		if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
			throw new BusinessRuleException("PASSWORD_UNCHANGED", "Contraseña sin cambios",
					"La contraseña nueva debe ser distinta de la actual.");
		}
		applyNewPassword(user, newPassword);
		// Se conserva la sesion desde la que se hizo el cambio; las demas se cierran.
		UUID currentFamily = sessionRepository.findById(principal.sessionId())
				.map(UserSession::getFamilyId).orElse(null);
		if (currentFamily != null) {
			sessionRepository.revokeAllExcept(user.getId(), currentFamily, SessionRevocationReason.PASSWORD_CHANGED,
					now);
		}
		else {
			sessionRepository.revokeAll(user.getId(), SessionRevocationReason.PASSWORD_CHANGED, now);
		}
		auditLogService.record(user.getId(), "PASSWORD_CHANGED", "user", user.getId());
		events.publishEvent(new PasswordChangedNotice(user.getEmail()));
	}

	private void applyNewPassword(User user, String newPassword) {
		String alias = profileRepository.findById(user.getId()).map(Profile::getAlias).orElse("");
		passwordPolicy.validate(newPassword, user.getEmail(), alias);
		user.changePassword(passwordEncoder.encode(newPassword));
		userRepository.saveAndFlush(user);
	}

	private static BusinessRuleException invalidToken() {
		return new BusinessRuleException("TOKEN_INVALID", "Enlace no válido",
				"El enlace no es válido o ya expiró. Solicita uno nuevo.");
	}

}
