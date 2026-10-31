package co.gymplatform.shared.audit;

import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Escribe en audit_logs (Diseno 05). Solo existe la operacion de AGREGAR:
 * no hay metodos para modificar ni borrar, y la base de datos tampoco lo
 * permite al usuario de la aplicacion (migracion V5).
 *
 * Se usa JdbcTemplate en lugar de una entidad JPA porque el registro es de
 * solo insercion. Participa en la misma transaccion que la operacion
 * auditada: si la operacion falla, tampoco queda el registro.
 */
@Service
public class AuditLogService {

	private final JdbcTemplate jdbcTemplate;
	private final EntityManager entityManager;

	public AuditLogService(JdbcTemplate jdbcTemplate, EntityManager entityManager) {
		this.jdbcTemplate = jdbcTemplate;
		this.entityManager = entityManager;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void record(UUID actorUserId, String action, String entityType, UUID entityId) {
		// Hibernate acumula los INSERT pendientes y los envia al final de la
		// transaccion. Se envian ahora para que existan las filas a las que
		// apunta la auditoria (por ejemplo, el usuario recien creado).
		entityManager.flush();
		jdbcTemplate.update("""
				INSERT INTO audit_logs (actor_user_id, action, entity_type, entity_id)
				VALUES (?, ?, ?, ?)
				""", actorUserId, action, entityType, entityId);
	}

}
