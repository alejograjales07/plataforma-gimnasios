package co.gymplatform.social.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.GymSettingsQueryService;
import co.gymplatform.identity.application.AccountQueryService;
import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ResourceNotFoundException;
import co.gymplatform.shared.error.TooManyRequestsException;
import co.gymplatform.shared.pagination.PageCursor;
import co.gymplatform.shared.text.PlainText;

/**
 * Comentarios en publicaciones de miembros y en noticias (Diseno 06, seccion 5).
 *
 * - En una publicacion comentan el autor y sus amigos; en una noticia, quien
 *   pueda leerla. Mismas reglas que para ver: lo que no se ve, no existe (404).
 * - 20 comentarios por dia para miembros y 100 para el personal.
 * - Borra el autor del comentario o el autor de la publicacion (borrado logico).
 * - No se muestran comentarios de personas con bloqueo de por medio.
 */
@Service
public class CommentService {

	static final int MEMBER_COMMENTS_PER_DAY = 20;
	static final int STAFF_COMMENTS_PER_DAY = 100;
	static final int MAX_BODY = 500;

	private final JdbcTemplate jdbc;
	private final CommunityGuard communityGuard;
	private final PostService postService;
	private final NewsService newsService;
	private final SocialGraph socialGraph;
	private final AccountQueryService accountQueryService;
	private final GymSettingsQueryService gymSettingsQueryService;
	private final CommunityNotifier communityNotifier;
	private final Clock clock;

	public CommentService(JdbcTemplate jdbc, CommunityGuard communityGuard, PostService postService,
			NewsService newsService, SocialGraph socialGraph, AccountQueryService accountQueryService,
			GymSettingsQueryService gymSettingsQueryService, CommunityNotifier communityNotifier, Clock clock) {
		this.jdbc = jdbc;
		this.communityGuard = communityGuard;
		this.postService = postService;
		this.newsService = newsService;
		this.socialGraph = socialGraph;
		this.accountQueryService = accountQueryService;
		this.gymSettingsQueryService = gymSettingsQueryService;
		this.communityNotifier = communityNotifier;
		this.clock = clock;
	}

	// --------------------------------------------------------- publicaciones

	@Transactional
	public CommentView commentOnPost(UUID me, UUID postId, String body) {
		communityGuard.requireCanParticipate(me);
		UUID author = postService.requireInteractable(me, postId);
		CommentView comment = insert(me, "post_id", postId, body);
		communityNotifier.postCommented(postId, author, me, comment.body());
		return comment;
	}

	@Transactional(readOnly = true)
	public CommentPage postComments(UUID me, UUID postId, String cursor) {
		communityGuard.requireMember(me);
		UUID postAuthor = postService.requireInteractable(me, postId);
		return page(me, "c.post_id = ?", postId, PageCursor.parse(cursor), postAuthor);
	}

	// -------------------------------------------------------------- noticias

	@Transactional
	public CommentView commentOnNews(UUID me, UUID newsId, String body) {
		newsService.requireReader(me);
		communityGuard.requireNotRestricted(me);
		newsService.requirePublished(newsId);
		return insert(me, "news_id", newsId, body);
	}

	@Transactional(readOnly = true)
	public CommentPage newsComments(UUID me, UUID newsId, String cursor) {
		newsService.requireReader(me);
		newsService.requirePublished(newsId);
		return page(me, "c.news_id = ?", newsId, PageCursor.parse(cursor), null);
	}

	// ----------------------------------------------------------------- borrar

	/** Borra el autor del comentario o el autor de la publicacion comentada. */
	@Transactional
	public void delete(UUID me, UUID commentId) {
		List<Map<String, Object>> rows = jdbc.queryForList("""
				SELECT c.author_id, p.author_id AS post_author
				FROM comments c LEFT JOIN posts p ON p.id = c.post_id
				WHERE c.id = ? AND c.status = 'VISIBLE' FOR UPDATE OF c""", commentId);
		if (rows.isEmpty()) {
			throw commentNotFound();
		}
		boolean ownComment = me.equals(rows.get(0).get("author_id"));
		boolean ownPost = me.equals(rows.get(0).get("post_author"));
		if (!ownComment && !ownPost) {
			throw commentNotFound();
		}
		Instant now = clock.instant();
		jdbc.update("""
				UPDATE comments SET status = 'DELETED_BY_AUTHOR', deleted_at = ?, updated_at = ? WHERE id = ?""",
				Timestamp.from(now), Timestamp.from(now), commentId);
	}

	/**
	 * Para reportar: el comentario debe estar visible y su publicacion o
	 * noticia debe poder verla quien reporta; sin bloqueo con el autor.
	 * Si no, 404. Devuelve el id del autor del comentario.
	 */
	public UUID requireVisibleComment(UUID me, UUID commentId) {
		List<Map<String, Object>> rows = jdbc.queryForList(
				"SELECT author_id, post_id, news_id FROM comments WHERE id = ? AND status = 'VISIBLE'", commentId);
		if (rows.isEmpty()) {
			throw commentNotFound();
		}
		Map<String, Object> row = rows.get(0);
		if (row.get("post_id") != null) {
			postService.requireInteractable(me, (UUID) row.get("post_id"));
		}
		else {
			newsService.requireReader(me);
			newsService.requirePublished((UUID) row.get("news_id"));
		}
		UUID author = (UUID) row.get("author_id");
		if (socialGraph.isBlockedEitherWay(me, author)) {
			throw commentNotFound();
		}
		return author;
	}

	// ---------------------------------------------------------------- ayudas

	private CommentView insert(UUID me, String targetColumn, UUID targetId, String body) {
		String clean = PlainText.clean(body);
		if (clean == null) {
			throw new BusinessRuleException("TEXT_REQUIRED", "Comentario vacío", "Escribe algo para comentar.");
		}
		if (clean.length() > MAX_BODY) {
			throw new BusinessRuleException("TEXT_TOO_LONG", "Comentario demasiado largo",
					"Un comentario admite hasta " + MAX_BODY + " caracteres.");
		}
		ZoneId zone = gymSettingsQueryService.gymZone();
		Instant now = clock.instant();
		Instant startOfDay = LocalDate.ofInstant(now, zone).atStartOfDay(zone).toInstant();
		int limit = isStaff(me) ? STAFF_COMMENTS_PER_DAY : MEMBER_COMMENTS_PER_DAY;
		Integer today = jdbc.queryForObject("SELECT count(*) FROM comments WHERE author_id = ? AND created_at >= ?",
				Integer.class, me, Timestamp.from(startOfDay));
		if (today != null && today >= limit) {
			throw TooManyRequestsException.dailyLimit("Llegaste al límite de " + limit + " comentarios por día.");
		}
		UUID id = jdbc.queryForObject("""
				INSERT INTO comments (%s, author_id, body, created_at, updated_at) VALUES (?, ?, ?, ?, ?)
				RETURNING id""".formatted(targetColumn), UUID.class, targetId, me, clean, Timestamp.from(now),
				Timestamp.from(now));
		String alias = accountQueryService.aliasesOf(List.of(me)).get(me);
		return new CommentView(id, alias, clean, now, true, true);
	}

	/** Personal = cualquier rol vigente distinto de MEMBER. */
	private boolean isStaff(UUID userId) {
		Boolean staff = jdbc.queryForObject("""
				SELECT EXISTS (SELECT 1 FROM user_roles
				               WHERE user_id = ? AND revoked_at IS NULL AND role_code <> 'MEMBER')""",
				Boolean.class, userId);
		return Boolean.TRUE.equals(staff);
	}

	/** Del mas antiguo al mas reciente (como una conversacion). */
	private CommentPage page(UUID me, String where, UUID targetId, PageCursor from, UUID postAuthor) {
		List<Object> args = new ArrayList<>(List.of(targetId));
		String sql = "SELECT c.id, c.author_id, c.body, c.created_at FROM comments c WHERE c.status = 'VISIBLE' AND "
				+ where;
		if (from != null) {
			sql += " AND (c.created_at, c.id) > (?, ?)";
			args.add(Timestamp.from(from.createdAt()));
			args.add(from.id());
		}
		sql += " ORDER BY c.created_at, c.id LIMIT ?";
		args.add(PageCursor.PAGE_SIZE + 1);
		Set<UUID> blocked = socialGraph.blockedEitherWayWith(me);
		List<Row> rows = jdbc.query(sql, (rs, i) -> new Row(rs.getObject("id", UUID.class),
				rs.getObject("author_id", UUID.class), rs.getString("body"), rs.getTimestamp("created_at").toInstant()),
				args.toArray());
		boolean more = rows.size() > PageCursor.PAGE_SIZE;
		List<Row> page = more ? rows.subList(0, PageCursor.PAGE_SIZE) : rows;
		String next = more ? new PageCursor(page.get(page.size() - 1).createdAt(), page.get(page.size() - 1).id())
				.format() : null;
		Map<UUID, String> aliases = accountQueryService.aliasesOf(page.stream().map(Row::authorId).distinct().toList());
		List<CommentView> items = page.stream().filter(r -> !blocked.contains(r.authorId()))
				.map(r -> new CommentView(r.id(), aliases.get(r.authorId()), r.body(), r.createdAt(),
						r.authorId().equals(me), r.authorId().equals(me) || me.equals(postAuthor)))
				.toList();
		return new CommentPage(items, next);
	}

	private static ResourceNotFoundException commentNotFound() {
		return new ResourceNotFoundException("COMMENT_NOT_FOUND", "Comentario no encontrado",
				"El comentario no existe o no puedes borrarlo.");
	}

	private record Row(UUID id, UUID authorId, String body, Instant createdAt) {
	}

	/** canDelete: soy el autor del comentario o de la publicacion comentada. */
	public record CommentView(UUID id, String authorAlias, String body, Instant createdAt, boolean mine,
			boolean canDelete) {
	}

	public record CommentPage(List<CommentView> items, String nextCursor) {
	}

}
