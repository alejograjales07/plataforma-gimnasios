package co.gymplatform.identity.infrastructure;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import co.gymplatform.identity.domain.OneTimeToken;
import co.gymplatform.identity.domain.TokenPurpose;

public interface OneTimeTokenRepository extends JpaRepository<OneTimeToken, UUID> {

	Optional<OneTimeToken> findByTokenHashAndPurpose(String tokenHash, TokenPurpose purpose);

	/** Invalida los tokens aun no usados de ese proposito (Diseno 04: uno nuevo anula los anteriores). */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			UPDATE OneTimeToken t SET t.usedAt = :now
			WHERE t.userId = :userId AND t.purpose = :purpose AND t.usedAt IS NULL
			""")
	int invalidatePending(@Param("userId") UUID userId, @Param("purpose") TokenPurpose purpose,
			@Param("now") Instant now);

}
