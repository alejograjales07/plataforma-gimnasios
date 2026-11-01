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
import co.gymplatform.social.application.PostService;
import co.gymplatform.social.application.PostService.PostPage;
import co.gymplatform.social.application.PostService.PostView;

/** Publicaciones de miembros y muro. */
@RestController
public class PostController {

	private final PostService postService;

	public PostController(PostService postService) {
		this.postService = postService;
	}

	/** GET /api/v1/feed[?cursor=] -> mis publicaciones y las de mis amigos. */
	@GetMapping("/api/v1/feed")
	public PostPage feed(@AuthenticationPrincipal AuthenticatedUser user,
			@RequestParam(required = false) String cursor) {
		return postService.feed(user.userId(), cursor);
	}

	@GetMapping("/api/v1/members/{alias}/posts")
	public PostPage byMember(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String alias,
			@RequestParam(required = false) String cursor) {
		return postService.byMember(user.userId(), alias, cursor);
	}

	@PostMapping("/api/v1/posts")
	@ResponseStatus(HttpStatus.CREATED)
	public PostView create(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody PostBody body) {
		return postService.create(user.userId(), body.body());
	}

	@GetMapping("/api/v1/posts/{id}")
	public PostView get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		return postService.get(user.userId(), id);
	}

	@PutMapping("/api/v1/posts/{id}")
	public PostView edit(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@Valid @RequestBody PostBody body) {
		return postService.edit(user.userId(), id, body.body());
	}

	@DeleteMapping("/api/v1/posts/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		postService.delete(user.userId(), id);
	}

	/** El limite real (1000) lo aplica el servicio sobre el texto limpio. */
	public record PostBody(
			@NotBlank(message = "Escribe algo para publicar")
			@Size(max = 2000, message = "La publicación es demasiado larga")
			String body) {
	}

}
