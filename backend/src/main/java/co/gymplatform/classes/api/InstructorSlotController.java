package co.gymplatform.classes.api;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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

import co.gymplatform.classes.application.InstructorSlotService;
import co.gymplatform.classes.application.InstructorSlotService.InstructorAvailability;
import co.gymplatform.classes.application.InstructorSlotService.NewSlot;
import co.gymplatform.classes.application.InstructorSlotService.SlotView;
import co.gymplatform.identity.application.AuthenticatedUser;

/** Franjas de clases personalizadas: agenda del instructor y disponibilidad para miembros. */
@RestController
public class InstructorSlotController {

	private final InstructorSlotService slotService;

	public InstructorSlotController(InstructorSlotService slotService) {
		this.slotService = slotService;
	}

	// --------------------------------------------------------- instructor

	@PostMapping("/api/v1/me/instructor-slots")
	@ResponseStatus(HttpStatus.CREATED)
	public SlotView create(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody NewSlotRequest request) {
		return slotService.create(user.userId(), new NewSlot(request.branchId(), request.date(), request.startTime(),
				request.durationMinutes(), request.priceCop(), request.notes()));
	}

	/** GET /api/v1/me/instructor-slots[?from=2026-11-10] -> mi agenda. */
	@GetMapping("/api/v1/me/instructor-slots")
	public List<SlotView> mine(@AuthenticationPrincipal AuthenticatedUser user,
			@RequestParam(required = false) LocalDate from) {
		return slotService.mine(user.userId(), from);
	}

	@PostMapping("/api/v1/me/instructor-slots/{id}/cancel")
	public SlotView cancel(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@Valid @RequestBody(required = false) CancelSlotRequest request) {
		return slotService.cancel(user.userId(), id, request == null ? null : request.reason());
	}

	// ----------------------------------------------------------- miembros

	/** GET /api/v1/instructors/{alias}/slots[?branchId=...] -> franjas libres, con tarifa y aviso de pago. */
	@GetMapping("/api/v1/instructors/{alias}/slots")
	public InstructorAvailability availability(@AuthenticationPrincipal AuthenticatedUser user,
			@PathVariable String alias, @RequestParam(required = false) UUID branchId) {
		return slotService.availability(user.userId(), alias, branchId);
	}

	/** Fecha y hora locales del gimnasio. */
	public record NewSlotRequest(
			@NotNull(message = "Indica la sede")
			UUID branchId,

			@NotNull(message = "Indica la fecha")
			LocalDate date,

			@NotNull(message = "Indica la hora de inicio")
			LocalTime startTime,

			@NotNull(message = "Indica la duración")
			@Min(value = 15, message = "La duración mínima es de 15 minutos")
			@Max(value = 240, message = "La duración máxima es de 4 horas")
			Integer durationMinutes,

			@NotNull(message = "Indica la tarifa")
			@Min(value = 0, message = "La tarifa no puede ser negativa")
			@Max(value = 10_000_000, message = "La tarifa es demasiado alta")
			Long priceCop,

			@Size(max = 600, message = "La nota es demasiado larga")
			String notes) {
	}

	public record CancelSlotRequest(
			@Size(max = 1000, message = "El motivo es demasiado largo")
			String reason) {
	}

}
