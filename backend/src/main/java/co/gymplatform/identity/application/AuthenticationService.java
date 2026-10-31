package co.gymplatform.identity.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.identity.application.AccessTokenService.IssuedAccessToken;
import co.gymplatform.identity.domain.SessionRevocationReason;
import co.gymplatform.identity.domain.User;
import co.gymplatform.identity.domain.UserSession;
import co.gymplatform.identity.domain.UserStatus;
import co.gymplatform.identity.infrastructure.UserRepository;
import co.gymplatform.identity.infrastructure.UserSessionRepository;
import co.gymplatform.shared.error.ForbiddenException;
import co.gymplatform.shared.error.UnauthorizedException;

/**
 * Inicio de sesion, renovacion de tokens y cierre de sesion (Diseno 04).
 *
 * Los errores 401 NO deshacen la transaccion (noRollbackFor): el contador de
 * intentos fallidos y la revocacion por reutilizacion de token DEBEN quedar
 * guardados aunque la respuesta sea un error.
 */
@Service
public class AuthenticationService {

	private static final Logger log = LoggerFactory.getLogger(AuthenticationService.class);

	private final UserRepository userRepository;
	private final UserSessionRepository sessionRepository;
	private final AccessTokenService accessTokenService;
	private final PasswordEncoder passwordEncoder;
	private final JwtProperties jwtProperties;
	private final LoginProperties loginProperties;
	private final Clock clock;
	/** Hash de una contrasena cualquiera, para igualar tiempos cuando el correo no existe. */
	private final String dummyHash;

	public AuthenticationService(UserRepository userRepository, UserSessionRepository sessionRepository,
			AccessTokenService accessTokenService, PasswordEncoder passwordEncoder, JwtProperties jwtProperties,
			LoginProperties loginProperties, Clock clock) {
		this.userRepository = userRepository;
		this.sessionRepository = sessionRepository;
		this.accessTokenService = accessTokenService;
		this.passwordEncoder = passwordEncoder;
		this.jwtProperties = jwtProperties;
		this.loginProperties = loginProperties;
		this.clock = clock;
		this.dummyHash = passwordEncoder.encode(SecureTokens.newToken());
	}

	@Transactional(noRollbackFor = UnauthorizedException.class)
	public TokenPair login(String email, String password, String deviceName, String userAgent) {
		Instant now = clock.instant();
		Optional<User> found = userRepository.findByEmail(email.strip().toLowerCase(Locale.ROOT));

		if (found.isEmpty()) {
			// Se calcula un hash igual, para que la respuesta tarde lo mismo exista o no el correo.
			passwordEncoder.matches(password, dummyHash);
			throw invalidCredentials();
		}
		User user = found.get();
		if (user.isTemporarilyLocked(now)) {
			// Mismo mensaje generico: no se revela que la cuenta existe ni que esta bloqueada.
			passwordEncoder.matches(password, dummyHash);
			log.info("Intento de inicio de sesion en cuenta bloqueada temporalmente: {}", user.getId());
			throw invalidCredentials();
		}
		if (!passwordEncoder.matches(password, user.getPasswordHash())) {
			user.registerFailedLogin(now, loginProperties.maxFailedAttempts(), loginProperties.lockDuration());
			log.info("Inicio de sesion fallido para la cuenta {}", user.getId());
			throw invalidCredentials();
		}
		// A partir de aqui la contrasena es correcta: ya se puede informar el estado de la cuenta.
		if (user.getStatus() == UserStatus.PENDING_VERIFICATION) {
			throw new ForbiddenException("EMAIL_NOT_VERIFIED", "Correo sin verificar",
					"Debes verificar tu correo antes de iniciar sesión. Revisa tu bandeja de entrada.");
		}
		if (user.getStatus() != UserStatus.ACTIVE) {
			throw invalidCredentials();
		}
		if (passwordEncoder.upgradeEncoding(user.getPasswordHash())) {
			user.replacePasswordHash(passwordEncoder.encode(password));
		}
		user.registerSuccessfulLogin(now);
		return openSession(user.getId(), UUID.randomUUID(), truncate(deviceName, 100), truncate(userAgent, 300), now);
	}

	@Transactional(noRollbackFor = UnauthorizedException.class)
	public TokenPair refresh(String rawRefreshToken) {
		Instant now = clock.instant();
		UserSession session = sessionRepository.findByRefreshTokenHash(SecureTokens.sha256Hex(rawRefreshToken))
				.orElseThrow(AuthenticationService::invalidRefreshToken);

		if (session.isRevoked()) {
			if (session.getRevokedReason() == SessionRevocationReason.ROTATED) {
				// Un token YA ROTADO se volvio a usar: posible robo. Se cierra toda la familia.
				sessionRepository.revokeFamily(session.getFamilyId(), SessionRevocationReason.TOKEN_REUSE, now);
				log.warn("Reutilizacion de token de renovacion detectada; familia {} revocada", session.getFamilyId());
			}
			throw invalidRefreshToken();
		}
		if (session.isExpired(now)) {
			throw invalidRefreshToken();
		}
		User user = userRepository.findById(session.getUserId()).orElseThrow(AuthenticationService::invalidRefreshToken);
		if (user.getStatus() != UserStatus.ACTIVE) {
			throw invalidRefreshToken();
		}
		session.revoke(now, SessionRevocationReason.ROTATED);
		return openSession(user.getId(), session.getFamilyId(), session.getDeviceName(), session.getUserAgent(), now);
	}

	@Transactional
	public void logout(UUID sessionId) {
		sessionRepository.findById(sessionId)
				.ifPresent(session -> session.revoke(clock.instant(), SessionRevocationReason.LOGOUT));
	}

	private TokenPair openSession(UUID userId, UUID familyId, String deviceName, String userAgent, Instant now) {
		String rawRefreshToken = SecureTokens.newToken();
		Instant refreshExpiresAt = now.plus(jwtProperties.refreshTokenTtl());
		UserSession session = sessionRepository.save(new UserSession(userId,
				SecureTokens.sha256Hex(rawRefreshToken), familyId, deviceName, userAgent, now, refreshExpiresAt));
		IssuedAccessToken accessToken = accessTokenService.issue(userId, session.getId());
		return new TokenPair(accessToken.value(), accessToken.expiresAt(), rawRefreshToken, refreshExpiresAt);
	}

	private static UnauthorizedException invalidCredentials() {
		return new UnauthorizedException("INVALID_CREDENTIALS", "Credenciales no válidas",
				"Correo o contraseña incorrectos.");
	}

	private static UnauthorizedException invalidRefreshToken() {
		return new UnauthorizedException("INVALID_REFRESH_TOKEN", "Sesión no válida",
				"Tu sesión expiró o no es válida. Inicia sesión de nuevo.");
	}

	private static String truncate(String value, int max) {
		if (value == null || value.isBlank()) {
			return null;
		}
		String stripped = value.strip();
		return stripped.length() <= max ? stripped : stripped.substring(0, max);
	}

	/** Tokens entregados al cliente. */
	public record TokenPair(String accessToken, Instant accessTokenExpiresAt, String refreshToken,
			Instant refreshTokenExpiresAt) {

		@Override
		public String toString() {
			return "TokenPair[accessTokenExpiresAt=" + accessTokenExpiresAt + "]";
		}

	}

}
