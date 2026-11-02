package co.gymplatform.classes.application;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.identity.application.AccountQueryService;

/**
 * Consultas de instructores que usan otras partes del modulo de clases.
 * (El alta, las solicitudes y la revocacion llegan en la Tarea 8B.6.)
 */
@Service
public class InstructorQueryService {

	private final JdbcTemplate jdbc;
	private final NamedParameterJdbcTemplate named;
	private final AccountQueryService accountQueryService;

	public InstructorQueryService(JdbcTemplate jdbc, AccountQueryService accountQueryService) {
		this.jdbc = jdbc;
		this.named = new NamedParameterJdbcTemplate(jdbc);
		this.accountQueryService = accountQueryService;
	}

	/** El gimnasio aprobo a esta persona como instructor en esa sede (y sigue vigente). */
	@Transactional(readOnly = true)
	public boolean isApprovedAt(UUID instructorUserId, UUID branchId) {
		return Boolean.TRUE.equals(jdbc.queryForObject("""
				SELECT EXISTS (SELECT 1 FROM instructor_authorizations
				               WHERE instructor_user_id = ? AND branch_id = ? AND status = 'APPROVED')""",
				Boolean.class, instructorUserId, branchId));
	}

	/** Nombre que se muestra: el nombre profesional o, si no tiene, su alias. */
	@Transactional(readOnly = true)
	public Map<UUID, String> namesOf(Collection<UUID> instructorIds) {
		Map<UUID, String> names = new HashMap<>();
		if (instructorIds.isEmpty()) {
			return names;
		}
		named.query("SELECT user_id, display_name FROM instructor_profiles WHERE user_id IN (:ids) AND display_name IS NOT NULL",
				Map.of("ids", instructorIds),
				rs -> {
					names.put(rs.getObject("user_id", UUID.class), rs.getString("display_name"));
				});
		accountQueryService.aliasesOf(instructorIds.stream().filter(id -> !names.containsKey(id)).toList())
				.forEach(names::put);
		return names;
	}

}
