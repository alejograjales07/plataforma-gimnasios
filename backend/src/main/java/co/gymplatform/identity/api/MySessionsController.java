package co.gymplatform.identity.api;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.identity.application.AuthenticatedUser;
import co.gymplatform.identity.application.SessionManagementService;
import co.gymplatform.identity.application.SessionManagementService.SessionView;

@RestController
@RequestMapping("/api/v1/me/sessions")
public class MySessionsController {

	private final SessionManagementService sessionManagementService;

	public MySessionsController(SessionManagementService sessionManagementService) {
		this.sessionManagementService = sessionManagementService;
	}

	/** GET /api/v1/me/sessions -> mis dispositivos con sesion abierta. */
	@GetMapping
	public List<SessionView> list(@AuthenticationPrincipal AuthenticatedUser user) {
		return sessionManagementService.listActive(user);
	}

	/** DELETE /api/v1/me/sessions/{id} -> cierra una de mis sesiones. */
	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void close(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		sessionManagementService.close(user, id);
	}

	/**
	 * DELETE /api/v1/me/sessions -> cierra TODAS mis sesiones.
	 * Con ?exceptCurrent=true conserva la del dispositivo actual.
	 */
	@DeleteMapping
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void closeAll(@AuthenticationPrincipal AuthenticatedUser user,
			@RequestParam(defaultValue = "false") boolean exceptCurrent) {
		sessionManagementService.closeAll(user, exceptCurrent);
	}

}
