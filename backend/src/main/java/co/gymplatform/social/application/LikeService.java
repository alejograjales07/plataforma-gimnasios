package co.gymplatform.social.application;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Me gusta" (la mancuerna): uno por persona y contenido. Dar dos veces o
 * quitar uno que no existe no es un error (operaciones idempotentes).
 * Se ve cuantos hay y si yo di el mio, nunca la lista de quienes.
 */
@Service
public class LikeService {

	private final JdbcTemplate jdbc;
	private final CommunityGuard communityGuard;
	private final PostService postService;
	private final NewsService newsService;

	public LikeService(JdbcTemplate jdbc, CommunityGuard communityGuard, PostService postService,
			NewsService newsService) {
		this.jdbc = jdbc;
		this.communityGuard = communityGuard;
		this.postService = postService;
		this.newsService = newsService;
	}

	@Transactional
	public LikeView likePost(UUID me, UUID postId) {
		communityGuard.requireCanParticipate(me);
		postService.requireInteractable(me, postId);
		jdbc.update("""
				INSERT INTO likes (user_id, post_id) VALUES (?, ?)
				ON CONFLICT (post_id, user_id) WHERE post_id IS NOT NULL DO NOTHING""", me, postId);
		return state("post_id", postId, me);
	}

	@Transactional
	public LikeView unlikePost(UUID me, UUID postId) {
		communityGuard.requireCanParticipate(me);
		postService.requireInteractable(me, postId);
		jdbc.update("DELETE FROM likes WHERE post_id = ? AND user_id = ?", postId, me);
		return state("post_id", postId, me);
	}

	@Transactional
	public LikeView likeNews(UUID me, UUID newsId) {
		newsService.requireReader(me);
		communityGuard.requireNotRestricted(me);
		newsService.requirePublished(newsId);
		jdbc.update("""
				INSERT INTO likes (user_id, news_id) VALUES (?, ?)
				ON CONFLICT (news_id, user_id) WHERE news_id IS NOT NULL DO NOTHING""", me, newsId);
		return state("news_id", newsId, me);
	}

	@Transactional
	public LikeView unlikeNews(UUID me, UUID newsId) {
		newsService.requireReader(me);
		communityGuard.requireNotRestricted(me);
		newsService.requirePublished(newsId);
		jdbc.update("DELETE FROM likes WHERE news_id = ? AND user_id = ?", newsId, me);
		return state("news_id", newsId, me);
	}

	private LikeView state(String column, UUID targetId, UUID me) {
		return jdbc.queryForObject("""
				SELECT count(*) AS likes, bool_or(user_id = ?) AS mine FROM likes WHERE %s = ?""".formatted(column),
				(rs, i) -> new LikeView(rs.getLong("likes"), rs.getBoolean("mine")), me, targetId);
	}

	public record LikeView(long likes, boolean likedByMe) {
	}

}
