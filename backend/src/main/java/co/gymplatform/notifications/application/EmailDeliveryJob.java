package co.gymplatform.notifications.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import co.gymplatform.notifications.application.EmailDeliveryService.DeliveryRun;

/**
 * Envia los correos pendientes cada minuto (por defecto). Se desactiva con
 * gym.notifications.scheduler-enabled=false (pruebas automaticas: llaman al
 * servicio directamente).
 */
@Component
@ConditionalOnProperty(prefix = "gym.notifications", name = "scheduler-enabled", havingValue = "true",
		matchIfMissing = true)
public class EmailDeliveryJob {

	private static final Logger log = LoggerFactory.getLogger(EmailDeliveryJob.class);

	private final EmailDeliveryService deliveryService;

	public EmailDeliveryJob(EmailDeliveryService deliveryService) {
		this.deliveryService = deliveryService;
	}

	@Scheduled(initialDelayString = "${gym.notifications.delivery-initial-delay-ms:30000}",
			fixedDelayString = "${gym.notifications.delivery-interval-ms:60000}")
	public void run() {
		try {
			DeliveryRun run = deliveryService.sendDue();
			if (run.total() > 0) {
				// Solo conteos: nunca correos ni contenido.
				log.info("Correos de avisos: {} enviados, {} para reintentar, {} fallidos, {} omitidos", run.sent(),
						run.retried(), run.failed(), run.skipped());
			}
		}
		catch (RuntimeException ex) {
			// Un fallo aqui no tumba el servidor; se reintenta en la proxima ejecucion.
			log.error("No se pudieron procesar los correos de avisos ({})", ex.getClass().getSimpleName());
		}
	}

}
