package co.gymplatform.notifications.application;

/** Correo de texto plano a enviar. */
public record EmailMessage(String to, String subject, String body) {

	/** No se imprime el cuerpo: puede contener enlaces con tokens. */
	@Override
	public String toString() {
		return "EmailMessage[to=" + to + ", subject=" + subject + "]";
	}

}
