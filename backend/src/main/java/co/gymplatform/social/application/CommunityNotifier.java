package co.gymplatform.social.application;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.identity.application.AccountQueryService;
import co.gymplatform.notifications.application.Notice;
import co.gymplatform.notifications.application.Notifier;
import co.gymplatform.notifications.domain.NotificationCategory;

/**
 * Avisos de comunidad (Diseno 09, seccion 3): solicitud de amistad recibida
 * y aceptada, y comentario en mi publicacion. Solo aliases. Los "me gusta"
 * no se avisan.
 *
 * Para no llenar la bandeja:
 * - Una solicitud entre las mismas dos personas se avisa una sola vez.
 * - Si el autor aun tiene sin leer el aviso de comentarios de una
 *   publicacion, los comentarios nuevos no crean otro aviso.
 * No hace falta revisar bloqueos: con un bloqueo no se puede enviar la
 * solicitud ni comentar la publicacion.
 */
@Component
public class CommunityNotifier {

	static final int EXCERPT = 80;

	private final JdbcTemplate jdbc;
	private final Notifier notifier;
	private final AccountQueryService accountQueryService;

	public CommunityNotifier(JdbcTemplate jdbc, Notifier notifier, AccountQueryService accountQueryService) {
		this.jdbc = jdbc;
		this.notifier = notifier;
		this.accountQueryService = accountQueryService;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void friendRequest(UUID requester, UUID addressee) {
		String alias = aliasOf(requester);
		notifier.notify(Notice.of(addressee, NotificationCategory.COMMUNITY, "FRIEND_REQUEST_RECEIVED",
				"Nueva solicitud de amistad", alias + " quiere ser tu amigo en la comunidad del gimnasio.",
				Map.of("alias", alias)).withDedupKey("FRIEND_REQUEST:" + requester + ":" + addressee));
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void friendAccepted(UUID requester, UUID accepter) {
		String alias = aliasOf(accepter);
		notifier.notify(Notice.of(requester, NotificationCategory.COMMUNITY, "FRIEND_REQUEST_ACCEPTED",
				alias + " aceptó tu solicitud de amistad", "Ahora pueden ver y comentar sus publicaciones.",
				Map.of("alias", alias)).withDedupKey("FRIEND_ACCEPTED:" + requester + ":" + accepter));
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void postCommented(UUID postId, UUID postAuthor, UUID commenter, String comment) {
		if (postAuthor.equals(commenter)) {
			return;
		}
		Boolean pending = jdbc.queryForObject("""
				SELECT EXISTS (SELECT 1 FROM notifications
				               WHERE user_id = ? AND type = 'POST_COMMENTED' AND read_at IS NULL
				                 AND data->>'postId' = ?)""", Boolean.class, postAuthor, postId.toString());
		if (Boolean.TRUE.equals(pending)) {
			return;
		}
		String excerpt = comment.length() <= EXCERPT ? comment : comment.substring(0, EXCERPT - 1).stripTrailing() + "…";
		notifier.notify(Notice.of(postAuthor, NotificationCategory.COMMUNITY, "POST_COMMENTED",
				aliasOf(commenter) + " comentó tu publicación", "“" + excerpt + "”", Map.of("postId", postId)));
	}

	private String aliasOf(UUID userId) {
		return accountQueryService.aliasesOf(List.of(userId)).getOrDefault(userId, "Alguien");
	}

}
