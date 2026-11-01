package co.gymplatform.gymmanagement.application;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Servicio PUBLICO: roles y permisos VIGENTES de una persona (Diseno 02).
 *
 * Distincion clave:
 * - Un rol GLOBAL (branch_id nulo, p. ej. GYM_ADMIN) da sus permisos en todo el gimnasio.
 * - Un rol POR SEDE (p. ej. BRANCH_ADMIN de "Centro") da sus permisos SOLO en esa sede.
 */
@Service
public class AuthorizationQueryService {

	private final JdbcTemplate jdbcTemplate;

	public AuthorizationQueryService(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	/**
	 * Todos los roles vigentes y los permisos que valen en TODO el gimnasio
	 * (solo los de asignaciones globales).
	 */
	@Transactional(readOnly = true)
	public RoleGrants grantsOf(UUID userId) {
		Set<String> roles = new HashSet<>(jdbcTemplate.queryForList(
				"SELECT DISTINCT role_code FROM user_roles WHERE user_id = ? AND revoked_at IS NULL",
				String.class, userId));
		Set<String> globalPermissions = new HashSet<>(jdbcTemplate.queryForList("""
				SELECT DISTINCT rp.permission_code
				FROM user_roles ur
				JOIN role_permissions rp ON rp.role_code = ur.role_code
				WHERE ur.user_id = ? AND ur.revoked_at IS NULL AND ur.branch_id IS NULL
				""", String.class, userId));
		return new RoleGrants(Set.copyOf(roles), Set.copyOf(globalPermissions));
	}

	/**
	 * ¿Tiene el permiso en esa sede? Vale una asignacion global o una
	 * asignacion de ESA sede. Con branchId nulo, solo valen las globales.
	 */
	@Transactional(readOnly = true)
	public boolean hasPermission(UUID userId, String permission, UUID branchId) {
		Boolean result = jdbcTemplate.queryForObject("""
				SELECT EXISTS (
				  SELECT 1
				  FROM user_roles ur
				  JOIN role_permissions rp ON rp.role_code = ur.role_code
				  WHERE ur.user_id = ? AND ur.revoked_at IS NULL AND rp.permission_code = ?
				    AND (ur.branch_id IS NULL OR ur.branch_id = ?)
				)
				""", Boolean.class, userId, permission, branchId);
		return Boolean.TRUE.equals(result);
	}

	/** ¿Tiene el permiso en todo el gimnasio o en ALGUNA sede? */
	@Transactional(readOnly = true)
	public boolean hasPermissionAnywhere(UUID userId, String permission) {
		Boolean result = jdbcTemplate.queryForObject("""
				SELECT EXISTS (
				  SELECT 1
				  FROM user_roles ur
				  JOIN role_permissions rp ON rp.role_code = ur.role_code
				  WHERE ur.user_id = ? AND ur.revoked_at IS NULL AND rp.permission_code = ?
				)
				""", Boolean.class, userId, permission);
		return Boolean.TRUE.equals(result);
	}

	@Transactional(readOnly = true)
	public boolean anyActiveAssignmentOf(String roleCode) {
		Boolean result = jdbcTemplate.queryForObject(
				"SELECT EXISTS (SELECT 1 FROM user_roles WHERE role_code = ? AND revoked_at IS NULL)",
				Boolean.class, roleCode);
		return Boolean.TRUE.equals(result);
	}

	/** permissions = permisos validos en todo el gimnasio (asignaciones globales). */
	public record RoleGrants(Set<String> roles, Set<String> permissions) {
	}

}
