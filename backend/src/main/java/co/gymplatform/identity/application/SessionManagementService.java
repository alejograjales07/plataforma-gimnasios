package co.gymplatform.identity.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.identity.domain.SessionRevocationReason;
import co.gymplatform.identity.domain.UserSession;
import co.gymplatform.identity.infrastructure.UserSessionRepository;
import co.gymplatform.shared.error.ResourceNotFoundException;

/**
 * Sesiones abiertas de la persona autenticada (Diseno 04, seccion 3.4).
 *
 * Para el usuario, una "sesion" es un dispositivo donde inicio sesion. En la
 * base de datos eso es una FAMILIA de filas (una por cada rotacion del token),
 * asi que el identificador publico de la sesion es el familyId.
 */
@Service
public class SessionManagementService {

	private final UserSessionRepository sessionRepository;
	private final Clock clock;

	public SessionManagementService(UserSessionRepository sessionRepository, Clock clock) {
		this.sessionRepository = sessionRepository;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public List<SessionView> listActive(AuthenticatedUser user) {
		Instant now = clock.instant();
		UUID currentFamily = currentFamily(user);
		return sessionRepository
				.findAllByUserIdAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(user.userId(), now)
				.stream()
				.map(row -> new SessionView(row.getFamilyId(), row.getDeviceName(), row.getUserAgent(),
						sessionRepository.findFamilyStart(row.getFamilyId()), row.getCreatedAt(), row.getExpiresAt(),
						row.getFamilyId().equals(currentFamily)))
				.toList();
	}

	/**
	 * Cierra una sesion propia. Si el id no existe o es de otra persona, se
	 * responde 404 igual en ambos casos (no se revela que exista).
	 */
	@Transactional
	public void close(AuthenticatedUser user, UUID sessionFamilyId) {
		boolean ownsActiveSession = sessionRepository
				.findAllByUserIdAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(user.userId(), clock.instant())
				.stream()
				.anyMatch(row -> row.getFamilyId().equals(sessionFamilyId));
		if (!ownsActiveSession) {
			throw new ResourceNotFoundException("SESSION_NOT_FOUND", "Sesión no encontrada",
					"No existe una sesión activa con ese identificador.");
		}
		sessionRepository.revokeFamily(sessionFamilyId, SessionRevocationReason.LOGOUT, clock.instant());
	}

	/** Cierra todas las sesiones; opcionalmente conserva la actual. */
	@Transactional
	public int closeAll(AuthenticatedUser user, boolean exceptCurrent) {
		Instant now = clock.instant();
		if (exceptCurrent) {
			return sessionRepository.revokeAllExcept(user.userId(), currentFamily(user),
					SessionRevocationReason.LOGOUT_ALL, now);
		}
		return sessionRepository.revokeAll(user.userId(), SessionRevocationReason.LOGOUT_ALL, now);
	}

	private UUID currentFamily(AuthenticatedUser user) {
		return sessionRepository.findById(user.sessionId()).map(UserSession::getFamilyId).orElse(null);
	}

	public record SessionView(UUID id, String deviceName, String userAgent, Instant startedAt,
			Instant lastRefreshedAt, Instant expiresAt, boolean current) {
	}

}
