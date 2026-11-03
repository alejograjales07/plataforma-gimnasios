package co.gymplatform.classes.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.AccessControl;
import co.gymplatform.gymmanagement.domain.Permissions;
import co.gymplatform.shared.audit.AuditLogService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.error.ResourceNotFoundException;
import co.gymplatform.shared.text.PlainText;

/**
 * Catalogo de actividades (Rumbaterapia, Spinning, Boxeo...). Es uno solo
 * para todo el gimnasio:
 * - Crear: cualquiera con classes.manage (tambien un administrador de sede,
 *   para no frenar una actividad nueva).
 * - Renombrar, desactivar o reactivar: solo con alcance global, porque
 *   afecta a todas las sedes.
 * Un tipo desactivado no admite horarios nuevos; los existentes siguen.
 */
@Service
public class ClassTypeService {

	static final int MAX_NAME = 60;
	static final int MAX_DESCRIPTION = 500;

	private final JdbcTemplate jdbc;
	private final AccessControl accessControl;
	private final AuditLogService auditLogService;
	private final Clock clock;

	public ClassTypeService(JdbcTemplate jdbc, AccessControl accessControl, AuditLogService auditLogService,
			Clock clock) {
		this.jdbc = jdbc;
		this.accessControl = accessControl;
		this.auditLogService = auditLogService;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public List<ClassTypeView> list(UUID actorId) {
		accessControl.requireAnywhere(actorId, Permissions.CLASSES_MANAGE);
		return jdbc.query("SELECT id, name, description, is_active FROM class_types ORDER BY lower(name)",
				(rs, i) -> new ClassTypeView(rs.getObject("id", UUID.class), rs.getString("name"),
						rs.getString("description"), rs.getBoolean("is_active")));
	}

	@Transactional
	public ClassTypeView create(UUID actorId, String name, String description) {
		accessControl.requireAnywhere(actorId, Permissions.CLASSES_MANAGE);
		String cleanName = requireName(name);
		String cleanDescription = optionalDescription(description);
		requireNameFree(cleanName, null);
		Instant now = clock.instant();
		UUID id = jdbc.queryForObject("""
				INSERT INTO class_types (name, description, created_at, updated_at) VALUES (?, ?, ?, ?) RETURNING id""",
				UUID.class, cleanName, cleanDescription, Timestamp.from(now), Timestamp.from(now));
		auditLogService.record(actorId, "CLASS_TYPE_CREATED", "class_type", id, null, null, Map.of("name", cleanName));
		return get(id);
	}

	@Transactional
	public ClassTypeView update(UUID actorId, UUID typeId, String name, String description) {
		accessControl.requireGlobal(actorId, Permissions.CLASSES_MANAGE);
		ClassTypeView before = lock(typeId);
		String cleanName = requireName(name);
		requireNameFree(cleanName, typeId);
		jdbc.update("UPDATE class_types SET name = ?, description = ?, updated_at = ? WHERE id = ?", cleanName,
				optionalDescription(description), Timestamp.from(clock.instant()), typeId);
		auditLogService.record(actorId, "CLASS_TYPE_UPDATED", "class_type", typeId, null,
				Map.of("name", before.name()), Map.of("name", cleanName));
		return get(typeId);
	}

	@Transactional
	public ClassTypeView changeStatus(UUID actorId, UUID typeId, boolean active) {
		accessControl.requireGlobal(actorId, Permissions.CLASSES_MANAGE);
		ClassTypeView before = lock(typeId);
		if (before.active() != active) {
			jdbc.update("UPDATE class_types SET is_active = ?, updated_at = ? WHERE id = ?", active,
					Timestamp.from(clock.instant()), typeId);
			auditLogService.record(actorId, active ? "CLASS_TYPE_ACTIVATED" : "CLASS_TYPE_DEACTIVATED", "class_type",
					typeId, null, Map.of("active", before.active()), Map.of("active", active));
		}
		return get(typeId);
	}

	/** Para crear horarios: el tipo existe y esta activo. Devuelve su nombre. */
	@Transactional(readOnly = true)
	public String requireActive(UUID typeId) {
		ClassTypeView type = get(typeId);
		if (!type.active()) {
			throw new BusinessRuleException("CLASS_TYPE_INACTIVE", "Actividad desactivada",
					"Esa actividad está desactivada; actívala antes de programar horarios nuevos.");
		}
		return type.name();
	}

	private ClassTypeView get(UUID typeId) {
		return find("SELECT id, name, description, is_active FROM class_types WHERE id = ?", typeId);
	}

	private ClassTypeView lock(UUID typeId) {
		return find("SELECT id, name, description, is_active FROM class_types WHERE id = ? FOR UPDATE", typeId);
	}

	private ClassTypeView find(String sql, UUID typeId) {
		List<ClassTypeView> found = jdbc.query(sql, (rs, i) -> new ClassTypeView(rs.getObject("id", UUID.class),
				rs.getString("name"), rs.getString("description"), rs.getBoolean("is_active")), typeId);
		if (found.isEmpty()) {
			throw new ResourceNotFoundException("CLASS_TYPE_NOT_FOUND", "Actividad no encontrada",
					"No existe una actividad con ese identificador.");
		}
		return found.get(0);
	}

	/** Se revisa ANTES de insertar: una violacion de indice abortaria la transaccion. */
	private void requireNameFree(String name, UUID exceptId) {
		Boolean taken = jdbc.queryForObject("""
				SELECT EXISTS (SELECT 1 FROM class_types WHERE lower(name) = lower(?) AND id IS DISTINCT FROM ?)""",
				Boolean.class, name, exceptId);
		if (Boolean.TRUE.equals(taken)) {
			throw new ConflictException("CLASS_TYPE_NAME_TAKEN", "Nombre en uso", "Ya existe una actividad con ese nombre.");
		}
	}

	private static String requireName(String name) {
		String clean = PlainText.clean(name);
		if (clean == null) {
			throw new BusinessRuleException("TEXT_REQUIRED", "Falta el nombre", "Escribe el nombre de la actividad.");
		}
		if (clean.length() > MAX_NAME) {
			throw new BusinessRuleException("TEXT_TOO_LONG", "Nombre demasiado largo",
					"El nombre admite hasta " + MAX_NAME + " caracteres.");
		}
		return clean;
	}

	private static String optionalDescription(String description) {
		String clean = PlainText.clean(description);
		if (clean != null && clean.length() > MAX_DESCRIPTION) {
			throw new BusinessRuleException("TEXT_TOO_LONG", "Descripción demasiado larga",
					"La descripción admite hasta " + MAX_DESCRIPTION + " caracteres.");
		}
		return clean;
	}

	public record ClassTypeView(UUID id, String name, String description, boolean active) {
	}

}
