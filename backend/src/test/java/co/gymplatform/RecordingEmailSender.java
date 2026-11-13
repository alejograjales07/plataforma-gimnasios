package co.gymplatform;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import co.gymplatform.notifications.application.EmailMessage;
import co.gymplatform.notifications.application.EmailSender;

/**
 * EmailSender de pruebas: guarda los correos en memoria en lugar de enviarlos.
 * failNext(n) simula que el servidor de correo esta caido en los n envios siguientes.
 */
public class RecordingEmailSender implements EmailSender {

	private final List<EmailMessage> sent = new CopyOnWriteArrayList<>();
	private final AtomicInteger failures = new AtomicInteger();

	@Override
	public void send(EmailMessage message) {
		if (failures.getAndUpdate(n -> Math.max(0, n - 1)) > 0) {
			throw new IllegalStateException("Servidor de correo no disponible (simulado)");
		}
		sent.add(message);
	}

	public void failNext(int count) {
		failures.set(count);
	}

	public List<EmailMessage> sent() {
		return List.copyOf(sent);
	}

	public List<EmailMessage> sentTo(String email) {
		return sent.stream().filter(message -> message.to().equals(email)).toList();
	}

	public void clear() {
		sent.clear();
		failures.set(0);
	}

}
