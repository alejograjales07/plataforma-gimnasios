package co.gymplatform.notifications.api;

import java.util.Map;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.identity.application.AuthenticatedUser;
import co.gymplatform.notifications.application.NotificationInboxService;
import co.gymplatform.notifications.application.NotificationInboxService.NotificationPage;
import co.gymplatform.notifications.application.NotificationInboxService.NotificationView;

/** Mi bandeja de avisos. Cada persona solo ve la suya. */
@RestController
@RequestMapping("/api/v1/me/notifications")
public class NotificationController {

	private final NotificationInboxService inboxService;

	public NotificationController(NotificationInboxService inboxService) {
		this.inboxService = inboxService;
	}

	@GetMapping
	public NotificationPage list(@AuthenticationPrincipal AuthenticatedUser user,
			@RequestParam(required = false) String cursor,
			@RequestParam(defaultValue = "false") boolean unreadOnly) {
		return inboxService.list(user.userId(), cursor, unreadOnly);
	}

	@GetMapping("/unread-count")
	public Map<String, Long> unreadCount(@AuthenticationPrincipal AuthenticatedUser user) {
		return Map.of("unread", inboxService.unreadCount(user.userId()));
	}

	@PostMapping("/{id}/read")
	public NotificationView markRead(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		return inboxService.markRead(user.userId(), id);
	}

	@PostMapping("/read-all")
	public Map<String, Integer> markAllRead(@AuthenticationPrincipal AuthenticatedUser user) {
		return Map.of("marked", inboxService.markAllRead(user.userId()));
	}

}
