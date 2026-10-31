package co.gymplatform.identity.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import co.gymplatform.identity.application.IdentityEmailEvents.PasswordChangedNotice;
import co.gymplatform.identity.application.IdentityEmailEvents.PasswordResetRequested;
import co.gymplatform.identity.application.IdentityEmailEvents.RegistrationAttemptNotice;
import co.gymplatform.identity.application.IdentityEmailEvents.VerificationEmailRequested;
import co.gymplatform.notifications.application.EmailMessage;
import co.gymplatform.notifications.application.EmailSender;

/**
 * Envia los correos del modulo identity DESPUES de confirmar la transaccion
 * (AFTER_COMMIT). Si el registro fallara y se deshiciera, no se envia nada.
 *
 * Un fallo al enviar no rompe la operacion del usuario: se registra en el log
 * y la persona puede pedir el reenvio.
 */
@Component
public class IdentityEmailListener {

	private static final Logger log = LoggerFactory.getLogger(IdentityEmailListener.class);

	private final EmailSender emailSender;
	private final IdentityProperties properties;

	public IdentityEmailListener(EmailSender emailSender, IdentityProperties properties) {
		this.emailSender = emailSender;
		this.properties = properties;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onVerificationEmailRequested(VerificationEmailRequested event) {
		long hours = properties.emailVerificationTtl().toHours();
		String body = """
				Hola,

				Para activar tu cuenta, abre este enlace (válido por %d horas):
				%s%s

				Si la aplicación te pide un código, usa este:
				%s

				Si no creaste esta cuenta, puedes ignorar este mensaje.
				""".formatted(hours, properties.emailVerificationLink(), event.rawToken(), event.rawToken());
		send(new EmailMessage(event.email(), "Activa tu cuenta", body));
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onRegistrationAttemptNotice(RegistrationAttemptNotice event) {
		String body = """
				Hola,

				Alguien intentó crear una cuenta con tu correo o tu documento de identidad.

				Si fuiste tú: ya tienes una cuenta. Inicia sesión o, si no recuerdas tu
				contraseña, usa la opción "Olvidé mi contraseña".

				Si no fuiste tú, puedes ignorar este mensaje. Tu cuenta no fue modificada.
				""";
		send(new EmailMessage(event.email(), "Intento de registro con tus datos", body));
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onPasswordResetRequested(PasswordResetRequested event) {
		long minutes = properties.passwordResetTtl().toMinutes();
		String body = """
				Hola,

				Recibimos una solicitud para restablecer tu contraseña.
				Abre este enlace (válido por %d minutos):
				%s%s

				Si la aplicación te pide un código, usa este:
				%s

				Si no solicitaste este cambio, ignora este mensaje: tu contraseña
				actual seguirá funcionando.
				""".formatted(minutes, properties.passwordResetLink(), event.rawToken(), event.rawToken());
		send(new EmailMessage(event.email(), "Restablece tu contraseña", body));
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onPasswordChanged(PasswordChangedNotice event) {
		String body = """
				Hola,

				La contraseña de tu cuenta acaba de cambiar y se cerraron tus otras sesiones.

				Si fuiste tú, no tienes que hacer nada.
				Si NO fuiste tú, usa de inmediato la opción "Olvidé mi contraseña" y
				avisa al gimnasio.
				""";
		send(new EmailMessage(event.email(), "Tu contraseña fue cambiada", body));
	}

	private void send(EmailMessage message) {
		try {
			emailSender.send(message);
		}
		catch (RuntimeException ex) {
			log.warn("No se pudo enviar el correo '{}' ({})", message.subject(), ex.getClass().getSimpleName());
		}
	}

}
