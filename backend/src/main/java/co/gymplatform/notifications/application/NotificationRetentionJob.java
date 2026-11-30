package co.gymplatform.notifications.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Todos los dias a las 3:30 a. m. (hora del gimnasio) borra los avisos
 * antiguos. Se desactiva con gym.notifications.scheduler-enabled=false.
 */
@Component
@ConditionalOnProperty(prefix = "gym.notifications", name = "scheduler-enabled", havingValue = "true",
		matchIfMissing = true)
public class NotificationRetentionJob {

	private static final Logger log = LoggerFactory.getLogger(NotificationRetentionJob.class);

	private final NotificationRetentionService retentionService;

	public NotificationRetentionJob(NotificationRetentionService retentionService) {
		this.retentionService = retentionService;
	}

	@Scheduled(cron = "0 30 3 * * *", zone = "${gym.default-timezone}")
	public void run() {
		try {
			int deleted = retentionService.purge();
			if (deleted > 0) {
				log.info("Avisos antiguos borrados: {}", deleted);
			}
		}
		catch (RuntimeException ex) {
			log.error("No se pudieron borrar los avisos antiguos ({})", ex.getClass().getSimpleName());
		}
	}

}
