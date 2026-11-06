package co.gymplatform.classes.application;

import org.springframework.stereotype.Component;

import co.gymplatform.gymmanagement.application.GymSettingsQueryService;

/**
 * Reglas de clases vigentes, leidas de la configuracion del gimnasio
 * (gym_settings, editable desde el panel; Diseno 08). Cada metodo consulta
 * el valor actual: un cambio en el panel aplica de inmediato hacia adelante.
 */
@Component
public class ClassRules {

	private final GymSettingsQueryService gymSettingsQueryService;

	public ClassRules(GymSettingsQueryService gymSettingsQueryService) {
		this.gymSettingsQueryService = gymSettingsQueryService;
	}

	/** Dias de anticipacion con que se abren las reservas de clases grupales. */
	public int bookingWindowDays() {
		return gymSettingsQueryService.rules().classBookingWindowDays();
	}

	/** Horas antes de una clase grupal hasta las que se puede cancelar. */
	public int cancelBeforeHours() {
		return gymSettingsQueryService.rules().classCancelBeforeHours();
	}

	/** Reservas futuras por persona (grupales y personalizadas, por separado). */
	public int maxActiveReservations() {
		return gymSettingsQueryService.rules().maxActiveReservations();
	}

	/** Semanas de sesiones generadas por adelantado. */
	public int sessionsAheadWeeks() {
		return gymSettingsQueryService.rules().classSessionsAheadWeeks();
	}

	/** Horas antes de una clase personalizada CONFIRMADA hasta las que el miembro cancela. */
	public int personalCancelBeforeHours() {
		return gymSettingsQueryService.rules().personalCancelBeforeHours();
	}

	/** Dias hacia adelante en que un instructor puede publicar franjas. */
	public int slotsAheadDays() {
		return gymSettingsQueryService.rules().instructorSlotsAheadDays();
	}

	/** Dias despues de una clase personalizada en que se puede calificar. */
	public int ratingWindowDays() {
		return gymSettingsQueryService.rules().ratingWindowDays();
	}

}
