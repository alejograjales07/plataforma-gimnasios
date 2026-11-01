package co.gymplatform.moderation.api;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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
import co.gymplatform.moderation.application.ModerationService;
import co.gymplatform.moderation.application.ModerationService.ContentType;
import co.gymplatform.moderation.application.ModerationService.ReportView;
import co.gymplatform.moderation.application.ModerationService.RestrictionView;
import co.gymplatform.moderation.application.ReportService;
import co.gymplatform.moderation.application.ReportService.NewReport;

/** Reportes de los miembros y panel de moderacion. */
@RestController
public class ModerationController {

	private final ReportService reportService;
	private final ModerationService moderationService;

	public ModerationController(ReportService reportService, ModerationService moderationService) {
		this.reportService = reportService;
		this.moderationService = moderationService;
	}

	/** POST /api/v1/reports -> respuesta neutra (no dice si se oculto algo). */
	@PostMapping("/api/v1/reports")
	@ResponseStatus(HttpStatus.CREATED)
	public ReportReceived report(@AuthenticationPrincipal AuthenticatedUser user,
			@Valid @RequestBody ReportRequest request) {
		reportService.report(user.userId(), new NewReport(request.targetType(), request.targetId(), request.alias(),
				request.reason(), request.details()));
		return new ReportReceived("Gracias. El equipo del gimnasio revisará tu reporte.");
	}

	@GetMapping("/api/v1/admin/moderation/reports")
	public List<ReportView> reports(@AuthenticationPrincipal AuthenticatedUser user,
			@RequestParam(required = false) String status) {
		return moderationService.reports(user.userId(), status);
	}

	@PostMapping("/api/v1/admin/moderation/reports/{id}/dismiss")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void dismiss(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@Valid @RequestBody NoteRequest request) {
		moderationService.dismissReport(user.userId(), id, request.note());
	}

	@PostMapping("/api/v1/admin/moderation/posts/{id}/hide")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void hidePost(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@Valid @RequestBody ReasonRequest request) {
		moderationService.hide(user.userId(), ContentType.POST, id, request.reason());
	}

	@PostMapping("/api/v1/admin/moderation/posts/{id}/restore")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void restorePost(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@Valid @RequestBody NoteRequest request) {
		moderationService.restore(user.userId(), ContentType.POST, id, request.note());
	}

	@PostMapping("/api/v1/admin/moderation/comments/{id}/hide")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void hideComment(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@Valid @RequestBody ReasonRequest request) {
		moderationService.hide(user.userId(), ContentType.COMMENT, id, request.reason());
	}

	@PostMapping("/api/v1/admin/moderation/comments/{id}/restore")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void restoreComment(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@Valid @RequestBody NoteRequest request) {
		moderationService.restore(user.userId(), ContentType.COMMENT, id, request.note());
	}

	@GetMapping("/api/v1/admin/moderation/restrictions")
	public List<RestrictionView> restrictions(@AuthenticationPrincipal AuthenticatedUser user) {
		return moderationService.activeRestrictions(user.userId());
	}

	@PostMapping("/api/v1/admin/moderation/users/{alias}/restrict")
	@ResponseStatus(HttpStatus.CREATED)
	public RestrictionView restrict(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String alias,
			@Valid @RequestBody RestrictRequest request) {
		return moderationService.restrict(user.userId(), alias, request.days(), request.reason());
	}

	@PostMapping("/api/v1/admin/moderation/users/{alias}/lift-restriction")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void lift(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String alias) {
		moderationService.liftRestriction(user.userId(), alias);
	}

	public record ReportRequest(
			@NotBlank(message = "Indica qué reportas: POST, COMMENT o USER")
			String targetType,

			UUID targetId,

			@Size(max = 30, message = "El alias es demasiado largo")
			String alias,

			@NotBlank(message = "Indica el motivo")
			String reason,

			@Size(max = 1000, message = "El detalle es demasiado largo")
			String details) {
	}

	public record ReasonRequest(
			@NotBlank(message = "Indica el motivo")
			@Size(max = 1000, message = "El motivo es demasiado largo")
			String reason) {
	}

	public record NoteRequest(
			@Size(max = 1000, message = "La nota es demasiado larga")
			String note) {
	}

	public record RestrictRequest(
			@NotNull(message = "Indica cuántos días")
			Integer days,

			@NotBlank(message = "Indica el motivo")
			@Size(max = 1000, message = "El motivo es demasiado largo")
			String reason) {
	}

	public record ReportReceived(String message) {
	}

}
