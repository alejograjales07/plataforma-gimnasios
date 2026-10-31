package co.gymplatform.identity.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import co.gymplatform.identity.domain.SessionRevocationReason;
import co.gymplatform.identity.domain.UserSession;

public interface UserSessionRepository extends JpaRepository<UserSession, UUID> {

	/**
	 * Bloquea la fila mientras dura la transaccion: si llegan dos renovaciones
	 * simultaneas con el mismo token, la segunda espera y ve el resultado de la primera.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<UserSession> findByRefreshTokenHash(String refreshTokenHash);

	/** Sesion vigente de una cuenta ACTIVA (se comprueba en cada peticion). */
	@Query("""
			SELECT count(s) > 0 FROM UserSession s JOIN User u ON u.id = s.userId
			WHERE s.id = :sessionId AND s.userId = :userId
			  AND s.revokedAt IS NULL AND s.expiresAt > :now
			  AND u.status = co.gymplatform.identity.domain.UserStatus.ACTIVE
			""")
	boolean isActive(@Param("sessionId") UUID sessionId, @Param("userId") UUID userId, @Param("now") Instant now);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			UPDATE UserSession s SET s.revokedAt = :now, s.revokedReason = :reason
			WHERE s.familyId = :familyId AND s.revokedAt IS NULL
			""")
	int revokeFamily(@Param("familyId") UUID familyId, @Param("reason") SessionRevocationReason reason,
			@Param("now") Instant now);

	/** Filas vigentes (una por familia = una por dispositivo con sesion abierta). */
	List<UserSession> findAllByUserIdAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(UUID userId,
			Instant now);

	/** Momento en que se inicio la sesion (la primera fila de la familia). */
	@Query("SELECT min(s.createdAt) FROM UserSession s WHERE s.familyId = :familyId")
	Instant findFamilyStart(@Param("familyId") UUID familyId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			UPDATE UserSession s SET s.revokedAt = :now, s.revokedReason = :reason
			WHERE s.userId = :userId AND s.revokedAt IS NULL AND s.familyId <> :keepFamilyId
			""")
	int revokeAllExcept(@Param("userId") UUID userId, @Param("keepFamilyId") UUID keepFamilyId,
			@Param("reason") SessionRevocationReason reason, @Param("now") Instant now);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			UPDATE UserSession s SET s.revokedAt = :now, s.revokedReason = :reason
			WHERE s.userId = :userId AND s.revokedAt IS NULL
			""")
	int revokeAll(@Param("userId") UUID userId, @Param("reason") SessionRevocationReason reason,
			@Param("now") Instant now);

}
