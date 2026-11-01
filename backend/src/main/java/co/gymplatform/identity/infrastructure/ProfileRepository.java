package co.gymplatform.identity.infrastructure;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import co.gymplatform.identity.domain.Profile;

public interface ProfileRepository extends JpaRepository<Profile, UUID> {

	boolean existsByAlias(String alias);

	Optional<Profile> findByAlias(String alias);

	/**
	 * Alias que empiezan por el prefijo. starts_with no interpreta "_" ni "%"
	 * como comodines (con LIKE, "ana_" encontraria tambien "anax").
	 */
	@Query(value = "SELECT * FROM profiles WHERE starts_with(alias, :prefix) ORDER BY alias LIMIT :limit",
			nativeQuery = true)
	List<Profile> searchByAliasPrefix(@Param("prefix") String prefix, @Param("limit") int limit);

}
