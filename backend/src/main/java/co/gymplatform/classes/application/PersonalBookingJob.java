package co.gymplatform.classes.application;

import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Cada 10 minutos cancela las solicitudes de clase personalizada que el
 * instructor no confirmo antes de la hora ("No fue confirmada a tiempo").
 * Se desactiva con gym.classes.scheduler-enabled=false (pruebas automaticas).
 */
@Component
@ConditionalOnProperty(prefix = "gym.classes", name = "scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class PersonalBookingJob {

	private static final Logger log = LoggerFactory.getLogger(PersonalBookingJob.class);

	private final PersonalBookingService bookingService;

	public PersonalBookingJob(PersonalBookingService bookingService) {
		this.bookingService = bookingService;
	}

	@Scheduled(fixedDelay = 10, initialDelay = 1, timeUnit = TimeUnit.MINUTES)
	public void expireUnconfirmed() {
		try {
			int expired = bookingService.expireUnconfirmed();
			if (expired > 0) {
				log.info("Solicitudes de clase personalizada vencidas sin confirmar: {}", expired);
			}
		}
		catch (RuntimeException ex) {
			// Se reintenta en la proxima ejecucion.
			log.error("No se pudieron vencer las solicitudes sin confirmar", ex);
		}
	}

}
