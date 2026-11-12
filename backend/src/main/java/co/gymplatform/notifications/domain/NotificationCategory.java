package co.gymplatform.notifications.domain;

/**
 * Grupos de avisos (Diseno 09, seccion 3). Cada persona enciende o apaga el
 * correo por grupo; la bandeja de la app siempre esta activa.
 */
public enum NotificationCategory {

	MEMBERSHIP(true),
	CLASS_CHANGES(true),
	CLASS_REMINDERS(false),
	INSTRUCTOR(true),
	COMMUNITY(false);

	private final boolean emailByDefault;

	NotificationCategory(boolean emailByDefault) {
		this.emailByDefault = emailByDefault;
	}

	/** Valor del correo mientras la persona no haya elegido otro. */
	public boolean emailByDefault() {
		return emailByDefault;
	}

}
