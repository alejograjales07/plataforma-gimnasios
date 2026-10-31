package co.gymplatform.gymmanagement.infrastructure;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import co.gymplatform.gymmanagement.domain.UserRole;

public interface UserRoleRepository extends JpaRepository<UserRole, UUID> {

	/** Roles vigentes de una persona. */
	List<UserRole> findAllByUserIdAndRevokedAtIsNull(UUID userId);

}
