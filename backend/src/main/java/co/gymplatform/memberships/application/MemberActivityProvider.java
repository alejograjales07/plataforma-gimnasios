package co.gymplatform.memberships.application;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonFormat;

/**
 * Actividad de un miembro en OTROS modulos (clases), para la ficha de
 * recepcion (Diseno 08, seccion 5). memberships define la interfaz y la
 * implementa el modulo de clases: asi memberships no depende de clases.
 */
public interface MemberActivityProvider {

	MemberActivity activityOf(UUID userId);

	/** upcoming: proximas clases (maximo 10); attendance: ultimos 30 dias. */
	record MemberActivity(List<UpcomingClass> upcoming, AttendanceSummary attendance) {

		public static final MemberActivity EMPTY = new MemberActivity(List.of(),
				new AttendanceSummary(0, 0, 0, 0));

	}

	/** kind: GROUP (clase grupal) o PERSONAL (clase personalizada). */
	record UpcomingClass(String kind, String title, String branchName, LocalDate date,
			@JsonFormat(pattern = "HH:mm") LocalTime startTime, String status) {
	}

	/** Grupales: asistio / no asistio. Personalizadas: realizadas / no asistio. */
	record AttendanceSummary(int groupAttended, int groupNoShow, int personalCompleted, int personalNoShow) {
	}

}
