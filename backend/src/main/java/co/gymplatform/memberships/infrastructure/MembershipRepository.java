package co.gymplatform.memberships.infrastructure;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import co.gymplatform.memberships.domain.Membership;

public interface MembershipRepository extends JpaRepository<Membership, UUID> {

	List<Membership> findAllByUserIdOrderByStartDateDesc(UUID userId);

	/** Ultimo dia cubierto por membresias no anuladas (nulo si no hay ninguna). */
	@Query("SELECT max(m.endDate) FROM Membership m WHERE m.userId = :userId AND m.cancelledAt IS NULL")
	LocalDate findLastCoveredDay(@Param("userId") UUID userId);

	/** ¿Alguna membresia no anulada se cruza con [start, end]? */
	@Query("""
			SELECT count(m) > 0 FROM Membership m
			WHERE m.userId = :userId AND m.cancelledAt IS NULL
			  AND m.startDate <= :end AND m.endDate >= :start""")
	boolean existsOverlap(@Param("userId") UUID userId, @Param("start") LocalDate start, @Param("end") LocalDate end);

}
