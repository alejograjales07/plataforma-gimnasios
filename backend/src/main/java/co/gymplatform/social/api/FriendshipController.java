package co.gymplatform.social.api;

import java.util.List;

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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.identity.application.AuthenticatedUser;
import co.gymplatform.social.application.FriendshipService;
import co.gymplatform.social.application.FriendshipService.PersonView;
import co.gymplatform.social.application.FriendshipService.RelationshipView;

/** Solicitudes de amistad, amigos y bloqueos. Todo por alias. */
@RestController
public class FriendshipController {

	private final FriendshipService friendshipService;

	public FriendshipController(FriendshipService friendshipService) {
		this.friendshipService = friendshipService;
	}

	@PostMapping("/api/v1/friend-requests")
	@ResponseStatus(HttpStatus.CREATED)
	public RelationshipView send(@AuthenticationPrincipal AuthenticatedUser user,
			@Valid @RequestBody FriendRequestBody body) {
		return friendshipService.sendRequest(user.userId(), body.alias());
	}

	@GetMapping("/api/v1/friend-requests/received")
	public List<PersonView> received(@AuthenticationPrincipal AuthenticatedUser user) {
		return friendshipService.receivedRequests(user.userId());
	}

	@GetMapping("/api/v1/friend-requests/sent")
	public List<PersonView> sent(@AuthenticationPrincipal AuthenticatedUser user) {
		return friendshipService.sentRequests(user.userId());
	}

	@PostMapping("/api/v1/friend-requests/{alias}/accept")
	public RelationshipView accept(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String alias) {
		return friendshipService.acceptRequest(user.userId(), alias);
	}

	@PostMapping("/api/v1/friend-requests/{alias}/reject")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void reject(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String alias) {
		friendshipService.rejectRequest(user.userId(), alias);
	}

	/** Cancelar una solicitud que YO envie. */
	@DeleteMapping("/api/v1/friend-requests/{alias}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void cancel(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String alias) {
		friendshipService.cancelRequest(user.userId(), alias);
	}

	@GetMapping("/api/v1/me/friends")
	public List<PersonView> friends(@AuthenticationPrincipal AuthenticatedUser user) {
		return friendshipService.friends(user.userId());
	}

	@DeleteMapping("/api/v1/me/friends/{alias}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void removeFriend(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String alias) {
		friendshipService.removeFriend(user.userId(), alias);
	}

	@GetMapping("/api/v1/me/blocks")
	public List<PersonView> blocked(@AuthenticationPrincipal AuthenticatedUser user) {
		return friendshipService.blocked(user.userId());
	}

	@PutMapping("/api/v1/me/blocks/{alias}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void block(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String alias) {
		friendshipService.block(user.userId(), alias);
	}

	@DeleteMapping("/api/v1/me/blocks/{alias}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void unblock(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String alias) {
		friendshipService.unblock(user.userId(), alias);
	}

	public record FriendRequestBody(
			@NotBlank(message = "Indica el alias")
			@Size(max = 30, message = "El alias es demasiado largo")
			String alias) {
	}

}
