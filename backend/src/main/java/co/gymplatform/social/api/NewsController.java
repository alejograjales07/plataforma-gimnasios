package co.gymplatform.social.api;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.identity.application.AuthenticatedUser;
import co.gymplatform.social.application.NewsService;
import co.gymplatform.social.application.NewsService.AdminNewsItem;
import co.gymplatform.social.application.NewsService.NewsItem;
import co.gymplatform.social.application.NewsService.NewsPage;

/** Noticias oficiales: inicio de los miembros y panel de publicacion. */
@RestController
public class NewsController {

	private final NewsService newsService;

	public NewsController(NewsService newsService) {
		this.newsService = newsService;
	}

	/** GET /api/v1/news[?cursor=...] -> noticias publicadas, 20 por pagina. */
	@GetMapping("/api/v1/news")
	public NewsPage list(@AuthenticationPrincipal AuthenticatedUser user,
			@RequestParam(required = false) String cursor) {
		return newsService.list(user.userId(), cursor);
	}

	@GetMapping("/api/v1/admin/news")
	public List<AdminNewsItem> adminList(@AuthenticationPrincipal AuthenticatedUser user) {
		return newsService.listForAdmin(user.userId());
	}

	@PostMapping("/api/v1/admin/news")
	@ResponseStatus(HttpStatus.CREATED)
	public NewsItem publish(@AuthenticationPrincipal AuthenticatedUser user,
			@Valid @RequestBody PublishNewsRequest request) {
		return newsService.publish(user.userId(), request.title(), request.body(), request.branchId());
	}

	@PostMapping("/api/v1/admin/news/{id}/withdraw")
	public NewsItem withdraw(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@Valid @RequestBody WithdrawNewsRequest request) {
		return newsService.withdraw(user.userId(), id, request.reason());
	}

	/** Los limites exactos (120 y 2000) los aplica el servicio sobre el texto limpio. */
	public record PublishNewsRequest(
			@NotBlank(message = "El título es obligatorio")
			@Size(max = 240, message = "El título es demasiado largo")
			String title,

			@NotBlank(message = "El texto es obligatorio")
			@Size(max = 4000, message = "El texto es demasiado largo")
			String body,

			/** Opcional: sede como etiqueta informativa. */
			UUID branchId) {
	}

	public record WithdrawNewsRequest(
			@NotBlank(message = "El motivo es obligatorio")
			@Size(max = 500, message = "El motivo es demasiado largo")
			String reason) {
	}

}
