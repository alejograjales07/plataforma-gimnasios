package co.gymplatform.classes.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.shared.error.BusinessRuleException;
import co.gymplatform.shared.error.ConflictException;
import co.gymplatform.shared.error.ResourceNotFoundException;

/**
 * Calificaciones de instructores: de 1 a 5 mancuernas (Diseno 07, seccion 4.1).
 *
 * - Solo el miembro que tomo la clase, solo si quedo REALIZADA (COMPLETED) y
 *   hasta gym.classes.rating-window-days dias despues de la clase.
 * - Una por clase y NO se puede cambiar (decision 2026-11-03).
 * - Sin comentarios por ahora (evita moderar resenas).
 * - El promedio y el numero solo se muestran con al menos 3 calificaciones,
 *   para que no se pueda deducir quien califico. Nadie, ni el instructor, ve
 *   la calificacion de una clase en particular.
 */
@Service
public class InstructorRatingService {

	/** Minimo de calificaciones para mostrar el promedio. */
	public static final int MIN_TO_SHOW = 3;

	private final JdbcTemplate jdbc;
	private final NamedParameterJdbcTemplate named;
	private final ClassesProperties properties;
	private final Clock clock;

	public InstructorRatingService(JdbcTemplate jdbc, ClassesProperties properties, Clock clock) {
		this.jdbc = jdbc;
		this.named = new NamedParameterJdbcTemplate(jdbc);
		this.properties = properties;
		this.clock = clock;
	}

	@Transactional
	public RatingResult rate(UUID memberId, UUID bookingId, int score) {
		if (score < 1 || score > 5) {
			throw new BusinessRuleException("SCORE_INVALID", "Calificación no válida", "Califica de 1 a 5 mancuernas.");
		}
		// Se bloquea la reserva: asi no choca con un cambio de resultado del instructor al mismo tiempo.
		List<Map<String, Object>> found = jdbc.queryForList("""
				SELECT b.status, b.instructor_user_id, s.ends_at
				FROM personal_bookings b JOIN instructor_slots s ON s.id = b.slot_id
				WHERE b.id = ? AND b.member_id = ? FOR UPDATE OF b""", bookingId, memberId);
		if (found.isEmpty()) {
			throw new ResourceNotFoundException("BOOKING_NOT_FOUND", "Reserva no encontrada",
					"No existe una reserva tuya con ese identificador.");
		}
		Map<String, Object> booking = found.get(0);
		if (!"COMPLETED".equals(booking.get("status"))) {
			throw new ConflictException("BOOKING_NOT_COMPLETED", "Clase no realizada",
					"Solo se califica una clase que el instructor marcó como realizada.");
		}
		Instant now = clock.instant();
		Instant endsAt = ((Timestamp) booking.get("ends_at")).toInstant();
		if (now.isAfter(endsAt.plus(Duration.ofDays(properties.ratingWindowDays())))) {
			throw new BusinessRuleException("RATING_WINDOW_CLOSED", "Plazo vencido",
					"Las clases se califican hasta " + properties.ratingWindowDays() + " días después.");
		}
		// Se revisa ANTES de insertar: violar la llave primaria abortaria la transaccion.
		Boolean rated = jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM instructor_ratings WHERE booking_id = ?)",
				Boolean.class, bookingId);
		if (Boolean.TRUE.equals(rated)) {
			throw new ConflictException("ALREADY_RATED", "Ya calificaste",
					"Ya calificaste esta clase. La calificación no se puede cambiar.");
		}
		jdbc.update("""
				INSERT INTO instructor_ratings (booking_id, member_id, instructor_user_id, score, created_at)
				VALUES (?, ?, ?, ?, ?)""", bookingId, memberId, booking.get("instructor_user_id"), score,
				Timestamp.from(now));
		return new RatingResult(bookingId, score);
	}

	/** Promedio de un instructor (nulo si aun no tiene al menos 3 calificaciones). */
	@Transactional(readOnly = true)
	public RatingSummary summaryOf(UUID instructorId) {
		return summariesOf(List.of(instructorId)).get(instructorId);
	}

	/** Promedios de varios instructores; solo aparecen los que tienen al menos 3. */
	@Transactional(readOnly = true)
	public Map<UUID, RatingSummary> summariesOf(Collection<UUID> instructorIds) {
		Map<UUID, RatingSummary> result = new HashMap<>();
		if (instructorIds.isEmpty()) {
			return result;
		}
		named.query("""
				SELECT instructor_user_id, round(avg(score)::numeric, 1) AS average, count(*) AS total
				FROM instructor_ratings WHERE instructor_user_id IN (:ids)
				GROUP BY instructor_user_id HAVING count(*) >= :minimum""",
				Map.of("ids", instructorIds, "minimum", MIN_TO_SHOW), rs -> {
					result.put(rs.getObject("instructor_user_id", UUID.class),
							new RatingSummary(rs.getBigDecimal("average").doubleValue(), rs.getInt("total")));
				});
		return result;
	}

	public record RatingResult(UUID bookingId, int score) {
	}

	/** average: de 1.0 a 5.0 mancuernas, con un decimal. */
	public record RatingSummary(double average, int count) {
	}

}
