package co.gymplatform.gymmanagement.infrastructure;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import co.gymplatform.gymmanagement.domain.Branch;
import co.gymplatform.gymmanagement.domain.BranchStatus;

/**
 * Acceso a la tabla "branches". Spring Data genera la implementacion a
 * partir del nombre de los metodos: no hay que escribir SQL.
 */
public interface BranchRepository extends JpaRepository<Branch, UUID> {

	/** SELECT ... WHERE status = ? ORDER BY name ASC */
	List<Branch> findAllByStatusOrderByNameAsc(BranchStatus status);

	/** SELECT ... WHERE slug = ? AND status = ? */
	Optional<Branch> findBySlugAndStatus(String slug, BranchStatus status);

	/** SELECT EXISTS(... WHERE slug = ?) */
	boolean existsBySlug(String slug);

	boolean existsByNameIgnoreCase(String name);

	/** Todas las sedes (tambien inactivas), para el panel administrativo. */
	List<Branch> findAllByOrderByNameAsc();

}
