package co.gymplatform.classes.api;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import co.gymplatform.classes.application.ClassScheduleService;
import co.gymplatform.classes.application.ClassScheduleService.NewSchedule;
import co.gymplatform.classes.application.ClassScheduleService.ScheduleCancellation;
import co.gymplatform.classes.application.ClassScheduleService.ScheduleView;
import co.gymplatform.classes.application.ClassSessionAdminService;
import co.gymplatform.classes.application.ClassSessionAdminService.SessionChange;
import co.gymplatform.classes.application.ClassTypeService;
import co.gymplatform.classes.application.ClassTypeService.ClassTypeView;
import co.gymplatform.identity.application.AuthenticatedUser;

/** Panel de clases grupales. Los permisos (classes.manage) los exige el servicio. */
@RestController
@RequestMapping("/api/v1/admin")
public class ClassAdminController {

	private final ClassTypeService classTypeService;
	private final ClassScheduleService classScheduleService;
	private final ClassSessionAdminService classSessionAdminService;

	public ClassAdminController(ClassTypeService classTypeService, ClassScheduleService classScheduleService,
			ClassSessionAdminService classSessionAdminService) {
		this.classTypeService = classTypeService;
		this.classScheduleService = classScheduleService;
		this.classSessionAdminService = classSessionAdminService;
	}

	// ------------------------------------------------------------ actividades

	@GetMapping("/class-types")
	public List<ClassTypeView> listTypes(@AuthenticationPrincipal AuthenticatedUser user) {
		return classTypeService.list(user.userId());
	}

	@PostMapping("/class-types")
	@ResponseStatus(HttpStatus.CREATED)
	public ClassTypeView createType(@AuthenticationPrincipal AuthenticatedUser user,
			@Valid @RequestBody ClassTypeRequest request) {
		return classTypeService.create(user.userId(), request.name(), request.description());
	}

	@PutMapping("/class-types/{id}")
	public ClassTypeView updateType(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@Valid @RequestBody ClassTypeRequest request) {
		return classTypeService.update(user.userId(), id, request.name(), request.description());
	}

	@PostMapping("/class-types/{id}/deactivate")
	public ClassTypeView deactivateType(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		return classTypeService.changeStatus(user.userId(), id, false);
	}

	@PostMapping("/class-types/{id}/activate")
	public ClassTypeView activateType(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
		return classTypeService.changeStatus(user.userId(), id, true);
	}

	// --------------------------------------------------------------- horarios

	/** GET /api/v1/admin/class-schedules?branchId=... */
	@GetMapping("/class-schedules")
	public List<ScheduleView> listSchedules(@AuthenticationPrincipal AuthenticatedUser user,
			@RequestParam UUID branchId) {
		return classScheduleService.listByBranch(user.userId(), branchId);
	}

	@PostMapping("/class-schedules")
	@ResponseStatus(HttpStatus.CREATED)
	public ScheduleView createSchedule(@AuthenticationPrincipal AuthenticatedUser user,
			@Valid @RequestBody CreateScheduleRequest request) {
		return classScheduleService.create(user.userId(), new NewSchedule(request.classTypeId(), request.branchId(),
				request.instructorUserId(), request.dayOfWeek(), request.startTime(), request.durationMinutes(),
				request.capacity(), request.validFrom(), request.validUntil()));
	}

	/** Cancela el horario completo: sesiones futuras, sus reservas y la noticia. */
	@PostMapping("/class-schedules/{id}/cancel")
	public ScheduleCancellation cancelSchedule(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@Valid @RequestBody CancelRequest request) {
		return classScheduleService.cancel(user.userId(), id, request.reason());
	}

	// ------------------------------------------------------ sesiones concretas

	/** Cancela una sola sesion (festivo, imprevisto) y sus reservas. */
	@PostMapping("/class-sessions/{id}/cancel")
	public SessionChange cancelSession(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@Valid @RequestBody CancelRequest request) {
		return classSessionAdminService.cancel(user.userId(), id, request.reason());
	}

	/** Reemplazo de instructor para una sola sesion. instructorUserId nulo = sin instructor. */
	@PutMapping("/class-sessions/{id}/instructor")
	public SessionChange changeInstructor(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
			@RequestBody ChangeInstructorRequest request) {
		return classSessionAdminService.changeInstructor(user.userId(), id, request.instructorUserId());
	}

	/** El limite exacto (500) lo aplica el servicio sobre el texto limpio. */
	public record CancelRequest(
			@NotBlank(message = "El motivo es obligatorio")
			@Size(max = 1000, message = "El motivo es demasiado largo")
			String reason) {
	}

	public record ChangeInstructorRequest(UUID instructorUserId) {
	}

	/** Los limites exactos (60 y 500) los aplica el servicio sobre el texto limpio. */
	public record ClassTypeRequest(
			@NotBlank(message = "El nombre es obligatorio")
			@Size(max = 120, message = "El nombre es demasiado largo")
			String name,

			@Size(max = 1000, message = "La descripción es demasiado larga")
			String description) {
	}

	public record CreateScheduleRequest(
			@NotNull(message = "Indica la actividad")
			UUID classTypeId,

			@NotNull(message = "Indica la sede")
			UUID branchId,

			/** Opcional: instructor aprobado en esa sede. */
			UUID instructorUserId,

			@NotNull(message = "Indica el día")
			@Min(value = 1, message = "El día va de 1 (lunes) a 7 (domingo)")
			@Max(value = 7, message = "El día va de 1 (lunes) a 7 (domingo)")
			Integer dayOfWeek,

			/** Hora local del gimnasio, por ejemplo "19:00". */
			@NotNull(message = "Indica la hora de inicio")
			LocalTime startTime,

			@NotNull(message = "Indica la duración")
			@Min(value = 15, message = "La duración mínima es de 15 minutos")
			@Max(value = 240, message = "La duración máxima es de 240 minutos")
			Integer durationMinutes,

			@NotNull(message = "Indica los cupos")
			@Min(value = 1, message = "Debe haber al menos 1 cupo")
			@Max(value = 200, message = "El máximo es de 200 cupos")
			Integer capacity,

			/** Opcional: desde cuando (por defecto, hoy). */
			LocalDate validFrom,

			/** Opcional: hasta cuando (por defecto, sin fecha final). */
			LocalDate validUntil) {
	}

}
