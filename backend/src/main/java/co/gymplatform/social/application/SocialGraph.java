package co.gymplatform.social.application;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import co.gymplatform.social.domain.Relationship;

/**
 * Consultas rapidas sobre amistades y bloqueos (tablas de V11), usadas por
 * todo el modulo social para decidir que puede ver cada persona.
 */
@Component
public class SocialGraph {

	private final JdbcTemplate jdbc;

	public SocialGraph(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/** ¿Alguno de los dos bloqueo al otro? */
	public boolean isBlockedEitherWay(UUID a, UUID b) {
		Boolean blocked = jdbc.queryForObject("""
				SELECT EXISTS (SELECT 1 FROM user_blocks
				               WHERE (blocker_id = ? AND blocked_id = ?) OR (blocker_id = ? AND blocked_id = ?))""",
				Boolean.class, a, b, b, a);
		return Boolean.TRUE.equals(blocked);
	}

	/** Personas con las que hay un bloqueo (en cualquier direccion). */
	public Set<UUID> blockedEitherWayWith(UUID userId) {
		List<UUID> ids = jdbc.queryForList("""
				SELECT blocked_id FROM user_blocks WHERE blocker_id = ?
				UNION
				SELECT blocker_id FROM user_blocks WHERE blocked_id = ?""", UUID.class, userId, userId);
		return new HashSet<>(ids);
	}

	public boolean areFriends(UUID a, UUID b) {
		return relationship(a, b) == Relationship.FRIENDS;
	}

	public Relationship relationship(UUID viewer, UUID target) {
		if (viewer.equals(target)) {
			return Relationship.SELF;
		}
		List<Relationship> found = jdbc.query("""
				SELECT requester_id, status FROM friendships
				WHERE (requester_id = ? AND addressee_id = ?) OR (requester_id = ? AND addressee_id = ?)""",
				(rs, i) -> {
					if ("ACCEPTED".equals(rs.getString("status"))) {
						return Relationship.FRIENDS;
					}
					return viewer.equals(rs.getObject("requester_id", UUID.class)) ? Relationship.REQUEST_SENT
							: Relationship.REQUEST_RECEIVED;
				}, viewer, target, target, viewer);
		return found.isEmpty() ? Relationship.NONE : found.get(0);
	}

}
