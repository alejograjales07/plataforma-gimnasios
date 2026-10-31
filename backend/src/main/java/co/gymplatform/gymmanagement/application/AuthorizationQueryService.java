package co.gymplatform.gymmanagement.application;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Servicio PUBLICO: roles y permisos VIGENTES de una persona (Diseno 02).
 * Se consulta en cada peticion autenticada.
 */
@Service
public class AuthorizationQueryService {

	private final JdbcTemplate jdbcTemplate;

	public AuthorizationQueryService(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@Transactional(readOnly = true)
	public RoleGrants grantsOf(UUID userId) {
		Set<String> roles = new HashSet<>();
		Set<String> permissions = new HashSet<>();
		jdbcTemplate.query("""
				SELECT ur.role_code, rp.permission_code
				FROM user_roles ur
				JOIN role_permissions rp ON rp.role_code = ur.role_code
				WHERE ur.user_id = ? AND ur.revoked_at IS NULL
				""", rs -> {
			roles.add(rs.getString("role_code"));
			permissions.add(rs.getString("permission_code"));
		}, userId);
		return new RoleGrants(Set.copyOf(roles), Set.copyOf(permissions));
	}

	public record RoleGrants(Set<String> roles, Set<String> permissions) {
	}

}
