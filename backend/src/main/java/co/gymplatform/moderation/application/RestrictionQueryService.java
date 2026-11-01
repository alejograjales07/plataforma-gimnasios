package co.gymplatform.moderation.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Servicio PUBLICO: ¿esta persona tiene una restriccion vigente? (V12). */
@Service
public class RestrictionQueryService {

	private final JdbcTemplate jdbc;
	private final Clock clock;

	public RestrictionQueryService(JdbcTemplate jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	/** Hasta cuando esta restringida, o vacio si no lo esta. */
	public Optional<Instant> activeRestrictionUntil(UUID userId) {
		Timestamp until = jdbc.queryForObject("""
				SELECT max(restricted_until) FROM user_restrictions
				WHERE user_id = ? AND lifted_at IS NULL AND restricted_until > ?""", Timestamp.class, userId,
				Timestamp.from(clock.instant()));
		return Optional.ofNullable(until).map(Timestamp::toInstant);
	}

}
