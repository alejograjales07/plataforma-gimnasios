package co.gymplatform.notifications.application;

/**
 * Envio de correos. Es una interfaz para poder cambiar de proveedor
 * (Mailpit en desarrollo, un servicio real en produccion) o simularlo
 * en las pruebas, sin tocar el resto del codigo.
 */
public interface EmailSender {

	void send(EmailMessage message);

}
