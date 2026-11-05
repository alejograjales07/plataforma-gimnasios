package co.gymplatform.classes.application;

import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.application.DashboardContributor;

/**
 * Indicadores de clases (Diseno 08, seccion 7), sobre las sesiones que ya
 * terminaron en los ultimos 30 dias y no fueron canceladas:
 * - ocupacion: cupos reservados / cupos ofrecidos;
 * - asistencia: asistio / asistencia marcada;
 * - las 5 actividades con mas reservas;
 * - clases personalizadas realizadas e instructores aprobados.
 * Los porcentajes son nulos cuando aun no hay datos (no 0 %, que confundiria).
 */
@Component
@Order(2)
public class ClassDashboard implements DashboardContributor {

	static final int TOP_CLASSES = 5;

	private final JdbcTemplate jdbc;

	public ClassDashboard(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	@Transactional(readOnly = true)
	public Map<String, Object> metrics(DashboardScope scope) {
		Timestamp since = Timestamp.from(scope.since());
		Timestamp now = Timestamp.from(scope.now());
		Object branch = scope.branchId();
		// Con espacio inicial explicito: los bloques de texto eliminan los espacios al final de linea.
		String endedSessions = " s.status = 'SCHEDULED' AND s.ends_at BETWEEN ? AND ?"
				+ " AND (?::uuid IS NULL OR s.branch_id = ?::uuid) ";

		Map<String, Object> occupancy = jdbc.queryForMap("""
				SELECT coalesce(sum(s.reserved_count), 0) AS reserved, coalesce(sum(s.capacity), 0) AS offered
				FROM class_sessions s WHERE """ + endedSessions, since, now, branch, branch);
		Map<String, Object> attendance = jdbc.queryForMap("""
				SELECT count(*) FILTER (WHERE r.attendance = 'ATTENDED') AS attended,
				       count(*) FILTER (WHERE r.attendance IS NOT NULL) AS marked
				FROM class_reservations r JOIN class_sessions s ON s.id = r.session_id
				WHERE r.status = 'BOOKED' AND """ + endedSessions, since, now, branch, branch);
		List<Map<String, Object>> top = jdbc.queryForList("""
				SELECT t.name AS "name", count(r.id) AS "reservations"
				FROM class_sessions s
				JOIN class_types t ON t.id = s.class_type_id
				JOIN class_reservations r ON r.session_id = s.id AND r.status = 'BOOKED'
				WHERE """ + endedSessions + """

				GROUP BY t.name ORDER BY count(r.id) DESC, t.name LIMIT ?""", since, now, branch, branch, TOP_CLASSES);

		Map<String, Object> metrics = new LinkedHashMap<>();
		metrics.put("classOccupancyPercent", percent(occupancy.get("reserved"), occupancy.get("offered")));
		metrics.put("classAttendancePercent", percent(attendance.get("attended"), attendance.get("marked")));
		metrics.put("topClasses", top);
		metrics.put("personalClassesCompleted", jdbc.queryForObject("""
				SELECT count(*) FROM personal_bookings b JOIN instructor_slots s ON s.id = b.slot_id
				WHERE b.status = 'COMPLETED' AND b.outcome_at BETWEEN ? AND ?
				  AND (?::uuid IS NULL OR s.branch_id = ?::uuid)""", Long.class, since, now, branch, branch));
		metrics.put("approvedInstructors", jdbc.queryForObject("""
				SELECT count(DISTINCT instructor_user_id) FROM instructor_authorizations
				WHERE status = 'APPROVED' AND (?::uuid IS NULL OR branch_id = ?::uuid)""", Long.class, branch, branch));
		return metrics;
	}

	/** Porcentaje con un decimal; nulo si no hay base para calcularlo. */
	private static Double percent(Object part, Object whole) {
		long total = ((Number) whole).longValue();
		if (total == 0) {
			return null;
		}
		return Math.round(((Number) part).longValue() * 1000.0 / total) / 10.0;
	}

}
