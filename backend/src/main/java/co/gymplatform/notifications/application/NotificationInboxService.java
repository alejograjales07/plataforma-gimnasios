package co.gymplatform.notifications.application;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.notifications.domain.NotificationCategory;
import co.gymplatform.shared.error.ResourceNotFoundException;
import co.gymplatform.shared.pagination.PageCursor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Bandeja de avisos de cada persona (Diseno 09, secciones 7 y 8).
 * Todas las consultas filtran por el usuario autenticado: un aviso ajeno
 * responde 404, igual que uno que no existe.
 */
@Service
public class NotificationInboxService {

	private static final String COLUMNS = "id, category, type, title, body, data::text AS data, created_at, read_at";

	private final JdbcTemplate jdbc;
	private final JsonMapper jsonMapper;
	private final Clock clock;

	public NotificationInboxService(JdbcTemplate jdbc, JsonMapper jsonMapper, Clock clock) {
		this.jdbc = jdbc;
		this.jsonMapper = jsonMapper;
		this.clock = clock;
	}

	/** La mas reciente primero, de 20 en 20. */
	@Transactional(readOnly = true)
	public NotificationPage list(UUID userId, String cursor, boolean unreadOnly) {
		PageCursor from = PageCursor.parse(cursor);
		StringBuilder sql = new StringBuilder("SELECT " + COLUMNS + " FROM notifications WHERE user_id = ?");
		List<Object> args = new ArrayList<>();
		args.add(userId);
		if (unreadOnly) {
			sql.append(" AND read_at IS NULL");
		}
		if (from != null) {
			sql.append(" AND (created_at, id) < (?, ?)");
			args.add(Timestamp.from(from.createdAt()));
			args.add(from.id());
		}
		sql.append(" ORDER BY created_at DESC, id DESC LIMIT ?");
		args.add(PageCursor.PAGE_SIZE + 1);
		List<NotificationView> rows = jdbc.query(sql.toString(), this::view, args.toArray());
		boolean more = rows.size() > PageCursor.PAGE_SIZE;
		List<NotificationView> page = more ? rows.subList(0, PageCursor.PAGE_SIZE) : rows;
		String next = more ? new PageCursor(page.get(page.size() - 1).createdAt(), page.get(page.size() - 1).id())
				.format() : null;
		return new NotificationPage(List.copyOf(page), next);
	}

	@Transactional(readOnly = true)
	public long unreadCount(UUID userId) {
		Long count = jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ? AND read_at IS NULL",
				Long.class, userId);
		return count == null ? 0 : count;
	}

	/** Marcar como leido. Repetirlo no cambia la fecha de la primera lectura. */
	@Transactional
	public NotificationView markRead(UUID userId, UUID notificationId) {
		List<NotificationView> updated = jdbc.query("UPDATE notifications SET read_at = COALESCE(read_at, ?)"
				+ " WHERE id = ? AND user_id = ? RETURNING " + COLUMNS, this::view,
				Timestamp.from(clock.instant()), notificationId, userId);
		if (updated.isEmpty()) {
			throw new ResourceNotFoundException("NOTIFICATION_NOT_FOUND", "Aviso no encontrado",
					"No tienes un aviso con ese identificador.");
		}
		return updated.get(0);
	}

	/** @return cuantos avisos estaban sin leer. */
	@Transactional
	public int markAllRead(UUID userId) {
		return jdbc.update("UPDATE notifications SET read_at = ? WHERE user_id = ? AND read_at IS NULL",
				Timestamp.from(clock.instant()), userId);
	}

	private NotificationView view(ResultSet rs, int row) throws SQLException {
		Timestamp readAt = rs.getTimestamp("read_at");
		return new NotificationView(rs.getObject("id", UUID.class),
				NotificationCategory.valueOf(rs.getString("category")), rs.getString("type"), rs.getString("title"),
				rs.getString("body"), jsonMapper.readTree(rs.getString("data")), readAt != null,
				rs.getTimestamp("created_at").toInstant(), readAt == null ? null : readAt.toInstant());
	}

	public record NotificationView(UUID id, NotificationCategory category, String type, String title, String body,
			JsonNode data, boolean read, Instant createdAt, Instant readAt) {
	}

	public record NotificationPage(List<NotificationView> items, String nextCursor) {
	}

}
