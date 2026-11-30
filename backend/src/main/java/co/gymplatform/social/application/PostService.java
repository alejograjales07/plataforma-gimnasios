package co.gymplatform.social.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.identity.application.AccountQueryService;
import co.gymplatform.identity.application.ProfileService;
import co.gymplatform.identity.application.ProfileService.PublicProfile;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.error.ResourceNotFoundException;
import co.gymplatform.shared.error.TooManyRequestsException;
import co.gymplatform.shared.pagination.PageCursor;
import co.gymplatform.shared.text.PlainText;

/**
 * Publicaciones de miembros y muro (Diseno 06, seccion 4).
 *
 * - Las ve el autor y sus AMIGOS (sin bloqueo de por medio). Para el resto
 *   "no existen" (404).
 * - 1 publicacion por dia (fecha del gimnasio). Borrar no devuelve el cupo.
 * - El autor edita (queda "editada") y borra (borrado logico).
 * - Si el autor se vence, sus publicaciones siguen visibles para sus amigos.
 * - Una publicacion oculta por moderacion solo la ve su autor, marcada.
 */
@Service
public class PostService {

	static final int POSTS_PER_DAY = 1;
	static final int MAX_BODY = 1000;

	/** Columnas comunes; el primer parametro es quien mira (para "me gusta"). */
	private static final String SELECT_POSTS = """
			SELECT p.id, p.author_id, p.body, p.status, p.edited_at, p.created_at,
			       (SELECT count(*) FROM likes l WHERE l.post_id = p.id) AS likes,
			       (SELECT count(*) FROM comments c WHERE c.post_id = p.id AND c.status = 'VISIBLE') AS comments,
			       EXISTS (SELECT 1 FROM likes l WHERE l.post_id = p.id AND l.user_id = ?) AS liked_by_me
			FROM posts p
			""";

	/** Amigos aceptados de una persona (dos parametros: la persona, dos veces mas abajo). */
	private static final String FRIENDS_OF = """
			SELECT CASE WHEN f.requester_id = ? THEN f.addressee_id ELSE f.requester_id END
			FROM friendships f
			WHERE f.status = 'ACCEPTED' AND (f.requester_id = ? OR f.addressee_id = ?)""";

	private final JdbcTemplate jdbc;
	private final CommunityGuard communityGuard;
	private final SocialGraph socialGraph;
	private final ProfileService profileService;
	private final AccountQueryService accountQueryService;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final Clock clock;

	public PostService(JdbcTemplate jdbc, CommunityGuard communityGuard, SocialGraph socialGraph,
			ProfileService profileService, AccountQueryService accountQueryService,
			GymSettingsQueryService gymSettingsQueryService, Clock clock) {
		this.jdbc = jdbc;
		this.communityGuard = communityGuard;
		this.socialGraph = socialGraph;
		this.profileService = profileService;
		this.accountQueryService = accountQueryService;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.clock = clock;
	}

	@Transactional
	public PostView create(UUID me, String body) {
		communityGuard.requireCanParticipate(me);
		String clean = requireBody(body);
		ZoneId zone = gymSettingsQueryService.gymZone();
		Instant now = clock.instant();
		Instant startOfDay = LocalDate.ofInstant(now, zone).atStartOfDay(zone).toInstant();
		// Cuenta tambien las borradas: borrar y volver a publicar no da otro cupo.
		Integer today = jdbc.queryForObject("SELECT count(*) FROM posts WHERE author_id = ? AND created_at >= ?",
				Integer.class, me, Timestamp.from(startOfDay));
		if (today != null && today >= POSTS_PER_DAY) {
			throw TooManyRequestsException.dailyLimit(
					"Ya hiciste tu publicación de hoy. Mañana podrás publicar de nuevo.");
		}
		UUID id = jdbc.queryForObject("""
				INSERT INTO posts (author_id, body, created_at, updated_at) VALUES (?, ?, ?, ?) RETURNING id""",
				UUID.class, me, clean, Timestamp.from(now), Timestamp.from(now));
		return get(me, id);
	}

	@Transactional
	public PostView edit(UUID me, UUID postId, String body) {
		communityGuard.requireCanParticipate(me);
		String status = ownStatus(me, postId);
		if ("HIDDEN_BY_MODERATION".equals(status)) {
			throw new ConflictException("POST_HIDDEN", "Publicación oculta",
					"Esta publicación fue ocultada por moderación y no se puede editar.");
		}
		Instant now = clock.instant();
		jdbc.update("UPDATE posts SET body = ?, edited_at = ?, updated_at = ? WHERE id = ?", requireBody(body),
				Timestamp.from(now), Timestamp.from(now), postId);
		return get(me, postId);
	}

	@Transactional
	public void delete(UUID me, UUID postId) {
		communityGuard.requireMember(me);
		ownStatus(me, postId);
		Instant now = clock.instant();
		jdbc.update("""
				UPDATE posts SET status = 'DELETED_BY_AUTHOR', deleted_at = ?, updated_at = ? WHERE id = ?""",
				Timestamp.from(now), Timestamp.from(now), postId);
	}

	@Transactional(readOnly = true)
	public PostView get(UUID me, UUID postId) {
		communityGuard.requireMember(me);
		List<Row> found = query(me, "p.id = ?", List.of(postId), null);
		if (found.isEmpty() || !canSee(me, found.get(0))) {
			throw postNotFound();
		}
		return found.get(0).view();
	}

	/** Muro: mis publicaciones y las de mis amigos. */
	@Transactional(readOnly = true)
	public PostPage feed(UUID me, String cursor) {
		communityGuard.requireMember(me);
		String where = """
				((p.author_id = ? AND p.status IN ('VISIBLE', 'HIDDEN_BY_MODERATION'))
				 OR (p.status = 'VISIBLE' AND p.author_id IN (%s)))""".formatted(FRIENDS_OF);
		return page(me, where, List.of(me, me, me, me), PageCursor.parse(cursor));
	}

	/** Publicaciones de una persona: solo si soy yo o somos amigos (si no, lista vacia). */
	@Transactional(readOnly = true)
	public PostPage byMember(UUID me, String alias, String cursor) {
		communityGuard.requireMember(me);
		PublicProfile profile = profileService.findByAlias(alias).orElseThrow(PostService::memberNotFound);
		UUID author = profile.userId();
		if (author.equals(me)) {
			return page(me, "p.author_id = ? AND p.status IN ('VISIBLE', 'HIDDEN_BY_MODERATION')", List.of(me),
					PageCursor.parse(cursor));
		}
		if (socialGraph.isBlockedEitherWay(me, author)) {
			throw memberNotFound();
		}
		if (!socialGraph.areFriends(me, author)) {
			return new PostPage(List.of(), null);
		}
		return page(me, "p.author_id = ? AND p.status = 'VISIBLE'", List.of(author), PageCursor.parse(cursor));
	}

	/**
	 * Para comentar o dar "me gusta": la publicacion debe estar visible y ser
	 * mia o de un amigo sin bloqueo. Si no, 404. Devuelve el id del autor.
	 */
	public UUID requireInteractable(UUID me, UUID postId) {
		List<Map<String, Object>> rows = jdbc.queryForList("SELECT author_id, status FROM posts WHERE id = ?", postId);
		if (rows.isEmpty() || !"VISIBLE".equals(rows.get(0).get("status"))) {
			throw postNotFound();
		}
		UUID author = (UUID) rows.get(0).get("author_id");
		if (!author.equals(me) && (!socialGraph.areFriends(me, author) || socialGraph.isBlockedEitherWay(me, author))) {
			throw postNotFound();
		}
		return author;
	}

	// ---------------------------------------------------------------- ayudas

	/** Estado de una publicacion MIA que no este borrada; si no, 404. */
	private String ownStatus(UUID me, UUID postId) {
		List<String> status = jdbc.queryForList("""
				SELECT status FROM posts WHERE id = ? AND author_id = ? AND status <> 'DELETED_BY_AUTHOR'
				FOR UPDATE""", String.class, postId, me);
		if (status.isEmpty()) {
			throw postNotFound();
		}
		return status.get(0);
	}

	private boolean canSee(UUID me, Row row) {
		if (row.view().mine()) {
			return !"DELETED_BY_AUTHOR".equals(row.view().status());
		}
		return "VISIBLE".equals(row.view().status()) && socialGraph.areFriends(me, row.authorId())
				&& !socialGraph.isBlockedEitherWay(me, row.authorId());
	}

	private PostPage page(UUID me, String where, List<Object> whereArgs, PageCursor from) {
		List<PostView> items = query(me, where, whereArgs, from).stream().map(Row::view).toList();
		boolean more = items.size() > PageCursor.PAGE_SIZE;
		List<PostView> page = more ? items.subList(0, PageCursor.PAGE_SIZE) : items;
		String next = more ? new PageCursor(page.get(page.size() - 1).createdAt(), page.get(page.size() - 1).id())
				.format() : null;
		return new PostPage(page, next);
	}

	private List<Row> query(UUID me, String where, List<Object> whereArgs, PageCursor from) {
		List<Object> args = new ArrayList<>();
		args.add(me);
		args.addAll(whereArgs);
		String sql = SELECT_POSTS + "WHERE " + where;
		if (from != null) {
			sql += " AND (p.created_at, p.id) < (?, ?)";
			args.add(Timestamp.from(from.createdAt()));
			args.add(from.id());
		}
		sql += " ORDER BY p.created_at DESC, p.id DESC LIMIT ?";
		args.add(PageCursor.PAGE_SIZE + 1);
		List<Row> rows = jdbc.query(sql, (rs, i) -> {
			UUID author = rs.getObject("author_id", UUID.class);
			return new Row(author, new PostView(rs.getObject("id", UUID.class), null, rs.getString("body"),
					rs.getString("status"), rs.getTimestamp("edited_at") != null,
					rs.getTimestamp("created_at").toInstant(), rs.getLong("likes"), rs.getLong("comments"),
					rs.getBoolean("liked_by_me"), author.equals(me)));
		}, args.toArray());
		Map<UUID, String> aliases = accountQueryService.aliasesOf(rows.stream().map(Row::authorId).distinct().toList());
		return rows.stream().map(r -> new Row(r.authorId(), r.view().withAuthorAlias(aliases.get(r.authorId()))))
				.toList();
	}

	private static String requireBody(String body) {
		String clean = PlainText.clean(body);
		if (clean == null) {
			throw new BusinessRuleException("TEXT_REQUIRED", "Publicación vacía", "Escribe algo para publicar.");
		}
		if (clean.length() > MAX_BODY) {
			throw new BusinessRuleException("TEXT_TOO_LONG", "Publicación demasiado larga",
					"Una publicación admite hasta " + MAX_BODY + " caracteres.");
		}
		return clean;
	}

	private static ResourceNotFoundException postNotFound() {
		return new ResourceNotFoundException("POST_NOT_FOUND", "Publicación no encontrada",
				"La publicación no existe o no tienes acceso a ella.");
	}

	private static ResourceNotFoundException memberNotFound() {
		return new ResourceNotFoundException("MEMBER_NOT_FOUND", "Miembro no encontrado",
				"No encontramos a ningún miembro con ese alias.");
	}

	/** Fila interna: el id del autor nunca sale de este servicio. */
	private record Row(UUID authorId, PostView view) {
	}

	/** Una publicacion vista por alguien: del autor solo sale el alias. mine = la escribi yo. */
	public record PostView(UUID id, String authorAlias, String body, String status, boolean edited, Instant createdAt,
			long likes, long comments, boolean likedByMe, boolean mine) {

		PostView withAuthorAlias(String alias) {
			return new PostView(id, alias, body, status, edited, createdAt, likes, comments, likedByMe, mine);
		}

	}

	public record PostPage(List<PostView> items, String nextCursor) {
	}

}
