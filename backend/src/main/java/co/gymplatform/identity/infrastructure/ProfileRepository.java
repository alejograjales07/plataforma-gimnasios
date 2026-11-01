package co.gymplatform.identity.infrastructure;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import co.gymplatform.identity.domain.Profile;

public interface ProfileRepository extends JpaRepository<Profile, UUID> {

	boolean existsByAlias(String alias);

	Optional<Profile> findByAlias(String alias);

}
