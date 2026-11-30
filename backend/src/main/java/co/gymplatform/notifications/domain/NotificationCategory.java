package co.gymplatform.notifications.domain;

/**
 * Grupos de avisos (Diseno 09, seccion 3). Cada persona enciende o apaga el
 * correo por grupo; la bandeja de la app siempre esta activa.
 */
public enum NotificationCategory {

	MEMBERSHIP(true, "membresía"),
	CLASS_CHANGES(true, "cambios en clases"),
	CLASS_REMINDERS(false, "recordatorios de clases"),
	INSTRUCTOR(true, "instructor"),
	COMMUNITY(false, "comunidad");

	private final boolean emailByDefault;
	private final String label;

	NotificationCategory(boolean emailByDefault, String label) {
		this.emailByDefault = emailByDefault;
		this.label = label;
	}

	/** Nombre del grupo para las personas (pie de los correos). */
	public String label() {
		return label;
	}

	/** Valor del correo mientras la persona no haya elegido otro. */
	public boolean emailByDefault() {
		return emailByDefault;
	}

}
