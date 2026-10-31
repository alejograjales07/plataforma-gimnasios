package co.gymplatform.shared.audit;

import java.util.Map;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

/**
 * Escribe en audit_logs (Diseno 05). Solo existe la operacion de AGREGAR:
 * no hay metodos para modificar ni borrar, y la base de datos tampoco lo
 * permite al usuario de la aplicacion (migracion V5).
 *
 * Se usa JdbcTemplate en lugar de una entidad JPA porque el registro es de
 * solo insercion. Participa en la misma transaccion que la operacion
 * auditada: si la operacion falla, tampoco queda el registro.
 *
 * NUNCA se guardan en before/after contrasenas, tokens ni numeros de
 * documento: solo identificadores y los valores de negocio que cambiaron.
 */
@Service
public class AuditLogService {

	private final JdbcTemplate jdbcTemplate;
	private final EntityManager entityManager;
	private final JsonMapper jsonMapper;

	public AuditLogService(JdbcTemplate jdbcTemplate, EntityManager entityManager, JsonMapper jsonMapper) {
		this.jdbcTemplate = jdbcTemplate;
		this.entityManager = entityManager;
		this.jsonMapper = jsonMapper;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void record(UUID actorUserId, String action, String entityType, UUID entityId) {
		record(actorUserId, action, entityType, entityId, null, null, null);
	}

	/**
	 * Version completa: sede afectada y valores anteriores y nuevos
	 * (por ejemplo, el rol asignado o las fechas corregidas).
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void record(UUID actorUserId, String action, String entityType, UUID entityId, UUID branchId,
			Map<String, ?> before, Map<String, ?> after) {
		// Hibernate acumula los INSERT pendientes y los envia al final de la
		// transaccion. Se envian ahora para que existan las filas a las que
		// apunta la auditoria (por ejemplo, el usuario recien creado).
		entityManager.flush();
		jdbcTemplate.update("""
				INSERT INTO audit_logs (actor_user_id, action, entity_type, entity_id, branch_id, before_data, after_data)
				VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb), CAST(? AS jsonb))
				""", actorUserId, action, entityType, entityId, branchId, toJson(before), toJson(after));
	}

	private String toJson(Map<String, ?> data) {
		return data == null ? null : jsonMapper.writeValueAsString(data);
	}

}
