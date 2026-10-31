package co.gymplatform.shared.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

/** Prueba unitaria (sin Spring ni base de datos) del limitador. */
class RateLimiterTests {

	/** Reloj que la prueba puede adelantar a voluntad. */
	private static final class MutableClock extends Clock {

		private Instant now = Instant.parse("2026-10-31T12:00:00Z");

		void advance(Duration duration) {
			now = now.plus(duration);
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now;
		}

	}

	@Test
	void permiteHastaElLimiteYLuegoIndicaCuantoEsperar() {
		MutableClock clock = new MutableClock();
		RateLimiter limiter = new RateLimiter(new RateLimitProperties(true), clock);

		for (int i = 0; i < 3; i++) {
			assertThat(limiter.tryAcquire("clave", 3, Duration.ofMinutes(10))).isEmpty();
		}
		clock.advance(Duration.ofMinutes(4));
		assertThat(limiter.tryAcquire("clave", 3, Duration.ofMinutes(10))).contains(Duration.ofMinutes(6));
	}

	@Test
	void alTerminarLaVentanaSeVuelveAPermitir() {
		MutableClock clock = new MutableClock();
		RateLimiter limiter = new RateLimiter(new RateLimitProperties(true), clock);
		for (int i = 0; i < 4; i++) {
			limiter.tryAcquire("clave", 3, Duration.ofMinutes(10));
		}

		clock.advance(Duration.ofMinutes(10));

		assertThat(limiter.tryAcquire("clave", 3, Duration.ofMinutes(10))).isEmpty();
	}

	@Test
	void cadaClaveTieneSuPropioContador() {
		RateLimiter limiter = new RateLimiter(new RateLimitProperties(true), new MutableClock());
		for (int i = 0; i < 5; i++) {
			limiter.tryAcquire("login|10.0.0.1", 3, Duration.ofMinutes(1));
		}
		assertThat(limiter.tryAcquire("login|10.0.0.2", 3, Duration.ofMinutes(1))).isEmpty();
	}

	@Test
	void desactivadoNuncaLimita() {
		RateLimiter limiter = new RateLimiter(new RateLimitProperties(false), new MutableClock());
		for (int i = 0; i < 100; i++) {
			assertThat(limiter.tryAcquire("clave", 1, Duration.ofMinutes(1))).isEmpty();
		}
	}

}
