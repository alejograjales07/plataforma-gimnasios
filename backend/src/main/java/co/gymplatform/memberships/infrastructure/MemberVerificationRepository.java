package co.gymplatform.memberships.infrastructure;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import co.gymplatform.memberships.domain.MemberVerification;

public interface MemberVerificationRepository extends JpaRepository<MemberVerification, UUID> {

	boolean existsByExternalClientIdAndUserIdNot(String externalClientId, UUID userId);

}
