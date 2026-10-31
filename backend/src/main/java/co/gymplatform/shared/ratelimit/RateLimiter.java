package co.gymplatform.shared.ratelimit;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Limitador de solicitudes en memoria, por "ventana fija": cada clave puede
 * usarse como maximo N veces por ventana de tiempo.
 *
 * Por que en memoria y no con Redis: cada gimnasio tiene su propia instalacion
 * de UNA sola instancia del backend (ADR 0002), asi que basta y no cuesta nada.
 * Limitaciones conocidas: se reinicia al reiniciar el backend y no se comparte
 * entre varias instancias. Si algun dia hay varias, se cambia esta clase.
 */
@Component
@EnableConfigurationProperties(RateLimitProperties.class)
public class RateLimiter {

	/** Por encima de este numero de claves se limpian las ventanas vencidas. */
	private static final int CLEANUP_THRESHOLD = 10_000;

	private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
	private final boolean enabled;
	private final Clock clock;

	public RateLimiter(RateLimitProperties properties, Clock clock) {
		this.enabled = properties.enabled();
		this.clock = clock;
	}

	/**
	 * Registra un uso de la clave. Devuelve vacio si esta permitido, o el
	 * tiempo que falta para que se libere la ventana si ya se supero el limite.
	 */
	public Optional<Duration> tryAcquire(String key, int limit, Duration window) {
		if (!enabled) {
			return Optional.empty();
		}
		Instant now = clock.instant();
		if (windows.size() > CLEANUP_THRESHOLD) {
			windows.values().removeIf(w -> !now.isBefore(w.end()));
		}
		Window current = windows.compute(key, (k, existing) -> (existing == null || !now.isBefore(existing.end()))
				? new Window(now.plus(window), 1)
				: new Window(existing.end(), existing.count() + 1));
		if (current.count() > limit) {
			return Optional.of(Duration.between(now, current.end()));
		}
		return Optional.empty();
	}

	private record Window(Instant end, int count) {
	}

}
