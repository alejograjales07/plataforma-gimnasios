package co.gymplatform.memberships.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Revisa cada 15 minutos los recordatorios de vencimiento. El servicio no
 * crea nada antes de las 8:00 (hora del gimnasio) ni repite avisos. Se
 * desactiva con gym.notifications.scheduler-enabled=false (pruebas).
 */
@Component
@ConditionalOnProperty(prefix = "gym.notifications", name = "scheduler-enabled", havingValue = "true",
		matchIfMissing = true)
public class MembershipReminderJob {

	private static final Logger log = LoggerFactory.getLogger(MembershipReminderJob.class);

	private final MembershipReminderService reminderService;

	public MembershipReminderJob(MembershipReminderService reminderService) {
		this.reminderService = reminderService;
	}

	@Scheduled(cron = "0 */15 * * * *")
	public void run() {
		try {
			int created = reminderService.runIfDue();
			if (created > 0) {
				log.info("Recordatorios de membresía creados: {}", created);
			}
		}
		catch (RuntimeException ex) {
			// Se reintenta en la proxima ejecucion; la clave unica evita duplicados.
			log.error("No se pudieron crear los recordatorios de membresía ({})", ex.getClass().getSimpleName());
		}
	}

}
