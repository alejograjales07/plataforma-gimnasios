package co.gymplatform;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import co.gymplatform.notifications.application.EmailMessage;
import co.gymplatform.notifications.application.EmailSender;

/** EmailSender de pruebas: guarda los correos en memoria en lugar de enviarlos. */
public class RecordingEmailSender implements EmailSender {

	private final List<EmailMessage> sent = new CopyOnWriteArrayList<>();

	@Override
	public void send(EmailMessage message) {
		sent.add(message);
	}

	public List<EmailMessage> sent() {
		return List.copyOf(sent);
	}

	public List<EmailMessage> sentTo(String email) {
		return sent.stream().filter(message -> message.to().equals(email)).toList();
	}

	public void clear() {
		sent.clear();
	}

}
