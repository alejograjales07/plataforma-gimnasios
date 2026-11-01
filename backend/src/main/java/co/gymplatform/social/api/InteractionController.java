package co.gymplatform.social.api;

import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.identity.application.AuthenticatedUser;
import co.gymplatform.social.application.CommentService;
import co.gymplatform.social.application.CommentService.CommentPage;
import co.gymplatform.social.application.CommentService.CommentView;
import co.gymplatform.social.application.LikeService;
import co.gymplatform.social.application.LikeService.LikeView;

/** Comentarios y "me gusta" en publicaciones y noticias. */
@RestController
public class InteractionController {

	private final CommentService commentService;
	private final LikeService likeService;

	public InteractionController(CommentService commentService, LikeService likeService) {
		this.commentService = commentService;
		this.likeService = likeService;
	}

	// ------------------------------------------------------------ comentarios

	@GetMapping("/api/v1/posts/{id}/comments")
	public CommentPage postComments(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@RequestParam(required = false) String cursor) {
		return commentService.postComments(user.userId(), id, cursor);
	}

	@PostMapping("/api/v1/posts/{id}/comments")
	@ResponseStatus(HttpStatus.CREATED)
	public CommentView commentPost(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@Valid @RequestBody CommentBody body) {
		return commentService.commentOnPost(user.userId(), id, body.body());
	}

	@GetMapping("/api/v1/news/{id}/comments")
	public CommentPage newsComments(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@RequestParam(required = false) String cursor) {
		return commentService.newsComments(user.userId(), id, cursor);
	}

	@PostMapping("/api/v1/news/{id}/comments")
	@ResponseStatus(HttpStatus.CREATED)
	public CommentView commentNews(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@Valid @RequestBody CommentBody body) {
		return commentService.commentOnNews(user.userId(), id, body.body());
	}

	@DeleteMapping("/api/v1/comments/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteComment(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		commentService.delete(user.userId(), id);
	}

	// --------------------------------------------------------------- me gusta

	@PutMapping("/api/v1/posts/{id}/like")
	public LikeView likePost(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		return likeService.likePost(user.userId(), id);
	}

	@DeleteMapping("/api/v1/posts/{id}/like")
	public LikeView unlikePost(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		return likeService.unlikePost(user.userId(), id);
	}

	@PutMapping("/api/v1/news/{id}/like")
	public LikeView likeNews(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		return likeService.likeNews(user.userId(), id);
	}

	@DeleteMapping("/api/v1/news/{id}/like")
	public LikeView unlikeNews(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		return likeService.unlikeNews(user.userId(), id);
	}

	/** El limite real (500) lo aplica el servicio sobre el texto limpio. */
	public record CommentBody(
			@NotBlank(message = "Escribe algo para comentar")
			@Size(max = 1000, message = "El comentario es demasiado largo")
			String body) {
	}

}
