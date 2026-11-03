package co.gymplatform.classes.api;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.classes.application.ClassReservationService;
import co.gymplatform.classes.application.ClassReservationService.ReservationView;
import co.gymplatform.classes.application.ClassRosterService;
import co.gymplatform.classes.application.ClassRosterService.Attendee;
import co.gymplatform.classes.application.ClassRosterService.Roster;
import co.gymplatform.identity.application.AuthenticatedUser;

/** Reservas de clases grupales (miembros) y lista de inscritos (personal). */
@RestController
public class ClassReservationController {

	private final ClassReservationService reservationService;
	private final ClassRosterService rosterService;

	public ClassReservationController(ClassReservationService reservationService, ClassRosterService rosterService) {
		this.reservationService = reservationService;
		this.rosterService = rosterService;
	}

	// ---------------------------------------------------------------- miembros

	@PostMapping("/api/v1/classes/sessions/{sessionId}/reservations")
	@ResponseStatus(HttpStatus.CREATED)
	public ReservationView reserve(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID sessionId) {
		return reservationService.reserve(user.userId(), sessionId);
	}

	@GetMapping("/api/v1/me/class-reservations")
	public List<ReservationView> myReservations(@AuthenticationPrincipal AuthenticatedUser user) {
		return reservationService.upcoming(user.userId());
	}

	@PostMapping("/api/v1/me/class-reservations/{id}/cancel")
	public ReservationView cancel(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		return reservationService.cancel(user.userId(), id);
	}

	// ---------------------------------------------------------------- personal

	@GetMapping("/api/v1/staff/class-sessions/{sessionId}/attendees")
	public Roster roster(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID sessionId) {
		return rosterService.roster(user.userId(), sessionId);
	}

	@PostMapping("/api/v1/staff/class-reservations/{id}/attendance")
	public Attendee markAttendance(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@Valid @RequestBody AttendanceRequest request) {
		return rosterService.markAttendance(user.userId(), id, request.attendance());
	}

	public record AttendanceRequest(
			@NotNull(message = "Indica la asistencia")
			@Pattern(regexp = "ATTENDED|NO_SHOW", message = "Usa ATTENDED o NO_SHOW")
			String attendance) {
	}

}
