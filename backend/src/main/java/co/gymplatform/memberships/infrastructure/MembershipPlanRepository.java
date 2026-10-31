package co.gymplatform.memberships.infrastructure;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import co.gymplatform.memberships.domain.MembershipPlan;

public interface MembershipPlanRepository extends JpaRepository<MembershipPlan, UUID> {

	boolean existsByCode(String code);

	boolean existsByNameIgnoreCase(String name);

	boolean existsByNameIgnoreCaseAndIdNot(String name, UUID id);

	/** Panel: todos, tambien los inactivos. */
	List<MembershipPlan> findAllByOrderBySortOrderAscNameAsc();

	/** Catalogo publico: solo los activos. */
	List<MembershipPlan> findAllByActiveTrueOrderBySortOrderAscNameAsc();

}
