package co.gymplatform.identity.infrastructure;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import co.gymplatform.identity.domain.User;

public interface UserRepository extends JpaRepository<User, UUID> {

	/** El correo se guarda siempre en minusculas, por eso basta la comparacion exacta. */
	boolean existsByEmail(String normalizedEmail);

	Optional<User> findByEmail(String normalizedEmail);

}
