package co.gymplatform.classes.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Revisa cada 5 minutos las clases que empiezan pronto y crea los
 * recordatorios. Se desactiva con gym.notifications.scheduler-enabled=false.
 */
@Component
@ConditionalOnProperty(prefix = "gym.notifications", name = "scheduler-enabled", havingValue = "true",
		matchIfMissing = true)
public class ClassReminderJob {

	private static final Logger log = LoggerFactory.getLogger(ClassReminderJob.class);

	private final ClassReminderService reminderService;

	public ClassReminderJob(ClassReminderService reminderService) {
		this.reminderService = reminderService;
	}

	@Scheduled(cron = "0 */5 * * * *")
	public void run() {
		try {
			int created = reminderService.remind();
			if (created > 0) {
				log.info("Recordatorios de clases creados: {}", created);
			}
		}
		catch (RuntimeException ex) {
			// Se reintenta en la proxima ejecucion; la clave unica evita duplicados.
			log.error("No se pudieron crear los recordatorios de clases ({})", ex.getClass().getSimpleName());
		}
	}

}
