package co.gymplatform.payments.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Vence las ordenes de pago abandonadas cada 5 minutos (por defecto). Se
 * desactiva con gym.payments.scheduler-enabled=false (pruebas automaticas:
 * llaman al servicio directamente).
 */
@Component
@ConditionalOnProperty(prefix = "gym.payments", name = "scheduler-enabled", havingValue = "true",
		matchIfMissing = true)
public class PaymentOrderExpiryJob {

	private static final Logger log = LoggerFactory.getLogger(PaymentOrderExpiryJob.class);

	private final PaymentOrderService orderService;

	public PaymentOrderExpiryJob(PaymentOrderService orderService) {
		this.orderService = orderService;
	}

	@Scheduled(initialDelayString = "${gym.payments.expiry-initial-delay-ms:60000}",
			fixedDelayString = "${gym.payments.expiry-interval-ms:300000}")
	public void run() {
		try {
			int expired = orderService.expireDue();
			if (expired > 0) {
				log.info("Ordenes de pago vencidas: {}", expired);
			}
		}
		catch (RuntimeException ex) {
			log.error("No se pudieron vencer las ordenes de pago ({})", ex.getClass().getSimpleName());
		}
	}

}
