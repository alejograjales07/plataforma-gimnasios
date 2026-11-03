package co.gymplatform.gymmanagement.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import co.gymplatform.gymmanagement.domain.UserRole;

public interface UserRoleRepository extends JpaRepository<UserRole, UUID> {

	/** Roles vigentes de una persona. */
	List<UserRole> findAllByUserIdAndRevokedAtIsNull(UUID userId);

	/** Asignaciones vigentes de ciertos roles en todo el gimnasio. */
	List<UserRole> findAllByRevokedAtIsNullAndRoleCodeInOrderByGrantedAtAsc(Collection<String> roleCodes);

	/** Asignaciones vigentes de ciertos roles en una sede. */
	List<UserRole> findAllByRevokedAtIsNullAndBranchIdAndRoleCodeInOrderByGrantedAtAsc(UUID branchId,
			Collection<String> roleCodes);

	boolean existsByUserIdAndRoleCodeAndBranchIdIsNullAndRevokedAtIsNull(UUID userId, String roleCode);

	boolean existsByUserIdAndRoleCodeAndBranchIdAndRevokedAtIsNull(UUID userId, String roleCode, UUID branchId);

	/** La asignacion vigente de un rol en una sede (si existe). */
	Optional<UserRole> findFirstByUserIdAndRoleCodeAndBranchIdAndRevokedAtIsNull(UUID userId, String roleCode,
			UUID branchId);

	/**
	 * Bloquea (SELECT ... FOR UPDATE) las asignaciones vigentes de un rol.
	 * Dos administradores que se revocan entre si al mismo tiempo quedan en
	 * fila: el segundo ve el resultado del primero y no puede dejar el
	 * gimnasio sin GYM_ADMIN.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT r FROM UserRole r WHERE r.roleCode = :roleCode AND r.revokedAt IS NULL ORDER BY r.id")
	List<UserRole> lockActiveByRole(@Param("roleCode") String roleCode);

}
