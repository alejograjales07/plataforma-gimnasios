package co.gymplatform.memberships.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import co.gymplatform.memberships.domain.MemberVerification;
import co.gymplatform.memberships.domain.VerificationStatus;

public interface MemberVerificationRepository extends JpaRepository<MemberVerification, UUID> {

	boolean existsByExternalClientIdAndUserIdNot(String externalClientId, UUID userId);

	List<MemberVerification> findAllByUserIdInAndStatus(Collection<UUID> userIds, VerificationStatus status);

}
