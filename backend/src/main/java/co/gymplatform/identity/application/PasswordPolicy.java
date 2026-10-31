package co.gymplatform.identity.application;

import java.util.Locale;

import org.springframework.stereotype.Component;

import co.gymplatform.shared.error.BusinessRuleException;

/**
 * Politica de contrasenas (Diseno 04, alineada con NIST SP 800-63B-4):
 * - entre 15 y 128 caracteres;
 * - sin reglas de composicion (no se exigen mayusculas ni simbolos);
 * - no puede contener el alias ni la parte del correo antes de "@";
 * - no puede aparecer en filtraciones conocidas.
 */
@Component
public class PasswordPolicy {

	public static final int MIN_LENGTH = 15;
	public static final int MAX_LENGTH = 128;

	private final BreachedPasswordChecker breachedPasswordChecker;

	public PasswordPolicy(BreachedPasswordChecker breachedPasswordChecker) {
		this.breachedPasswordChecker = breachedPasswordChecker;
	}

	public void validate(String password, String normalizedEmail, String alias) {
		int length = password.codePointCount(0, password.length());
		if (length < MIN_LENGTH) {
			throw new BusinessRuleException("PASSWORD_TOO_SHORT", "Contraseña demasiado corta",
					"La contraseña debe tener al menos " + MIN_LENGTH
							+ " caracteres. Puedes usar una frase, por ejemplo: mi rutina de los lunes.");
		}
		if (length > MAX_LENGTH) {
			throw new BusinessRuleException("PASSWORD_TOO_LONG", "Contraseña demasiado larga",
					"La contraseña puede tener como máximo " + MAX_LENGTH + " caracteres.");
		}
		String lowerPassword = password.toLowerCase(Locale.ROOT);
		String emailLocalPart = normalizedEmail.substring(0, normalizedEmail.indexOf('@'));
		boolean containsAlias = alias.length() >= 3 && lowerPassword.contains(alias);
		boolean containsEmail = emailLocalPart.length() >= 4 && lowerPassword.contains(emailLocalPart);
		if (containsAlias || containsEmail) {
			throw new BusinessRuleException("PASSWORD_CONTAINS_PERSONAL_DATA", "Contraseña no permitida",
					"La contraseña no puede contener tu alias ni tu correo.");
		}
		if (breachedPasswordChecker.isBreached(password)) {
			throw new BusinessRuleException("PASSWORD_BREACHED", "Contraseña comprometida",
					"Esta contraseña aparece en filtraciones de datos conocidas. Elige otra.");
		}
	}

}
