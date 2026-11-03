package co.gymplatform.classes.api;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.classes.application.InstructorRatingService;
import co.gymplatform.classes.application.InstructorRatingService.RatingResult;
import co.gymplatform.classes.application.PersonalBookingService;
import co.gymplatform.classes.application.PersonalBookingService.InstructorBooking;
import co.gymplatform.classes.application.PersonalBookingService.MemberBooking;
import co.gymplatform.identity.application.AuthenticatedUser;

/** Reservas de clases personalizadas: lado del miembro y lado del instructor. */
@RestController
public class PersonalBookingController {

	private final PersonalBookingService bookingService;
	private final InstructorRatingService ratingService;

	public PersonalBookingController(PersonalBookingService bookingService, InstructorRatingService ratingService) {
		this.bookingService = bookingService;
		this.ratingService = ratingService;
	}

	// ------------------------------------------------------------ miembro

	/** Solicitar una franja libre (queda REQUESTED hasta que el instructor confirme). */
	@PostMapping("/api/v1/instructor-slots/{slotId}/bookings")
	@ResponseStatus(HttpStatus.CREATED)
	public MemberBooking request(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID slotId) {
		return bookingService.request(user.userId(), slotId);
	}

	@GetMapping("/api/v1/me/personal-bookings")
	public List<MemberBooking> mine(@AuthenticationPrincipal AuthenticatedUser user) {
		return bookingService.memberBookings(user.userId());
	}

	@PostMapping("/api/v1/me/personal-bookings/{id}/cancel")
	public MemberBooking cancel(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		return bookingService.cancelByMember(user.userId(), id);
	}

	/** Calificar una clase realizada: de 1 a 5 mancuernas, una sola vez. */
	@PostMapping("/api/v1/me/personal-bookings/{id}/rating")
	@ResponseStatus(HttpStatus.CREATED)
	public RatingResult rate(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@Valid @RequestBody RatingRequest request) {
		return ratingService.rate(user.userId(), id, request.score());
	}

	// --------------------------------------------------------- instructor

	@GetMapping("/api/v1/me/instructor-bookings")
	public List<InstructorBooking> agenda(@AuthenticationPrincipal AuthenticatedUser user) {
		return bookingService.instructorBookings(user.userId());
	}

	@PostMapping("/api/v1/me/instructor-bookings/{id}/confirm")
	public InstructorBooking confirm(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		return bookingService.confirm(user.userId(), id);
	}

	/** Rechazar una solicitud o cancelar una clase confirmada (motivo obligatorio). */
	@PostMapping("/api/v1/me/instructor-bookings/{id}/cancel")
	public InstructorBooking cancelByInstructor(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@Valid @RequestBody ReasonRequest request) {
		return bookingService.cancelByInstructor(user.userId(), id, request.reason());
	}

	/** Despues de la clase: COMPLETED (realizada) o NO_SHOW (no asistio). */
	@PostMapping("/api/v1/me/instructor-bookings/{id}/outcome")
	public InstructorBooking outcome(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@Valid @RequestBody OutcomeRequest request) {
		return bookingService.markOutcome(user.userId(), id, request.outcome());
	}

	public record RatingRequest(
			@NotNull(message = "Indica la calificación")
			@Min(value = 1, message = "La calificación va de 1 a 5 mancuernas")
			@Max(value = 5, message = "La calificación va de 1 a 5 mancuernas")
			Integer score) {
	}

	public record ReasonRequest(
			@NotBlank(message = "El motivo es obligatorio")
			@Size(max = 1000, message = "El motivo es demasiado largo")
			String reason) {
	}

	public record OutcomeRequest(
			@NotNull(message = "Indica el resultado")
			@Pattern(regexp = "COMPLETED|NO_SHOW", message = "Usa COMPLETED o NO_SHOW")
			String outcome) {
	}

}
