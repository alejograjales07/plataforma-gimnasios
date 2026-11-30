package co.gymplatform.notifications.application;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import co.gymplatform.notifications.domain.NotificationCategory;
import co.gymplatform.shared.text.PlainText;

/**
 * Aviso que un modulo quiere entregar a una persona.
 *
 * @param data     identificadores para abrir la pantalla correcta en la app
 *                 (por ejemplo, membershipId). NUNCA datos privados.
 * @param dedupKey clave unica para avisos automaticos: si ya existe un aviso
 *                 con la misma clave, no se crea otro. Nula = sin control.
 */
public record Notice(UUID userId, NotificationCategory category, String type, String title, String body,
		Map<String, ?> data, String dedupKey) {

	static final int MAX_TITLE = 120;
	static final int MAX_BODY = 1000;

	public Notice {
		Objects.requireNonNull(userId, "userId");
		Objects.requireNonNull(category, "category");
		Objects.requireNonNull(type, "type");
		title = fit(PlainText.clean(title), MAX_TITLE, "title");
		body = fit(PlainText.clean(body), MAX_BODY, "body");
		data = data == null ? Map.of() : Map.copyOf(data);
	}

	public static Notice of(UUID userId, NotificationCategory category, String type, String title, String body,
			Map<String, ?> data) {
		return new Notice(userId, category, type, title, body, data, null);
	}

	public Notice withDedupKey(String key) {
		return new Notice(userId, category, type, title, body, data, key);
	}

	/** Los textos pueden incluir datos escritos por usuarios (un alias, un titulo): se recortan. */
	private static String fit(String text, int max, String field) {
		if (text == null) {
			throw new IllegalArgumentException("El aviso necesita " + field);
		}
		return text.length() <= max ? text : text.substring(0, max - 1).stripTrailing() + "…";
	}

}
