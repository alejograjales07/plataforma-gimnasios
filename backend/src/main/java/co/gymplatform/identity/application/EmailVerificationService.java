package co.gymplatform.identity.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.identity.application.IdentityEmailEvents.VerificationEmailRequested;
import co.gymplatform.identity.domain.OneTimeToken;
import co.gymplatform.identity.domain.TokenPurpose;
import co.gymplatform.identity.domain.User;
import co.gymplatform.identity.infrastructure.OneTimeTokenRepository;
import co.gymplatform.identity.infrastructure.UserRepository;
import co.gymplatform.shared.audit.AuditLogService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.ratelimit.RateLimiter;

/**
 * Verificacion de correo (Diseno 04, seccion 4).
 */
@Service
public class EmailVerificationService {

	private final OneTimeTokenRepository tokenRepository;
	private final UserRepository userRepository;
	private final AuditLogService auditLogService;
	private final ApplicationEventPublisher events;
	private final IdentityProperties properties;
	private final RateLimiter rateLimiter;
	private final Clock clock;

	public EmailVerificationService(OneTimeTokenRepository tokenRepository, UserRepository userRepository,
			AuditLogService auditLogService, ApplicationEventPublisher events, IdentityProperties properties,
			RateLimiter rateLimiter, Clock clock) {
		this.tokenRepository = tokenRepository;
		this.userRepository = userRepository;
		this.auditLogService = auditLogService;
		this.events = events;
		this.properties = properties;
		this.rateLimiter = rateLimiter;
		this.clock = clock;
	}

	/**
	 * Crea un token nuevo (anulando los anteriores) y pide el envio del correo.
	 * Debe llamarse dentro de una transaccion: el correo sale al confirmarla.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void issueAndSend(UUID userId, String email) {
		Instant now = clock.instant();
		tokenRepository.invalidatePending(userId, TokenPurpose.EMAIL_VERIFICATION, now);
		String rawToken = SecureTokens.newToken();
		tokenRepository.save(new OneTimeToken(userId, TokenPurpose.EMAIL_VERIFICATION,
				SecureTokens.sha256Hex(rawToken), now, now.plus(properties.emailVerificationTtl())));
		events.publishEvent(new VerificationEmailRequested(email, rawToken));
	}

	/** Confirma el correo con el token recibido. Cualquier problema da el mismo error. */
	@Transactional
	public void verify(String rawToken) {
		Instant now = clock.instant();
		OneTimeToken token = tokenRepository
				.findByTokenHashAndPurpose(SecureTokens.sha256Hex(rawToken), TokenPurpose.EMAIL_VERIFICATION)
				.filter(t -> t.isUsable(now))
				.orElseThrow(EmailVerificationService::invalidToken);
		User user = userRepository.findById(token.getUserId()).orElseThrow(EmailVerificationService::invalidToken);
		token.markUsed(now);
		user.markEmailVerified(now);
		auditLogService.record(user.getId(), "EMAIL_VERIFIED", "user", user.getId());
	}

	/** Reenvia la verificacion. La respuesta es la misma exista o no la cuenta. */
	@Transactional
	public void resend(String email) {
		String normalized = email.strip().toLowerCase(Locale.ROOT);
		// Maximo 3 reenvios por hora a una misma direccion (respuesta neutra igualmente).
		if (rateLimiter.tryAcquire("resend-email|" + normalized, 3, Duration.ofHours(1)).isPresent()) {
			return;
		}
		userRepository.findByEmail(normalized)
				.filter(User::isPendingVerification)
				.ifPresent(user -> issueAndSend(user.getId(), user.getEmail()));
	}

	private static BusinessRuleException invalidToken() {
		return new BusinessRuleException("TOKEN_INVALID", "Enlace no válido",
				"El enlace no es válido o ya expiró. Solicita uno nuevo.");
	}

}
