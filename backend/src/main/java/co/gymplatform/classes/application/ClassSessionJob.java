package co.gymplatform.classes.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Mantiene siempre generadas las sesiones de las proximas semanas: al
 * arrancar el servidor y todos los dias a las 00:10 (hora del gimnasio).
 * Se desactiva con gym.classes.scheduler-enabled=false (pruebas automaticas).
 */
@Component
@ConditionalOnProperty(prefix = "gym.classes", name = "scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class ClassSessionJob {

	private static final Logger log = LoggerFactory.getLogger(ClassSessionJob.class);

	private final ClassSessionGenerator generator;

	public ClassSessionJob(ClassSessionGenerator generator) {
		this.generator = generator;
	}

	@EventListener(ApplicationReadyEvent.class)
	public void onStartup() {
		run();
	}

	@Scheduled(cron = "0 10 0 * * *", zone = "${gym.default-timezone}")
	public void daily() {
		run();
	}

	private void run() {
		try {
			int created = generator.generateAll();
			log.info("Sesiones de clases generadas: {}", created);
		}
		catch (RuntimeException ex) {
			// Un fallo aqui no debe tumbar el servidor; se reintenta en la proxima ejecucion.
			log.error("No se pudieron generar las sesiones de clases", ex);
		}
	}

}
