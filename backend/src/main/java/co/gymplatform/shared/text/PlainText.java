package co.gymplatform.shared.text;

import java.util.regex.Pattern;

/**
 * Limpieza de texto escrito por usuarios (biografias, publicaciones,
 * comentarios). La API solo maneja TEXTO PLANO: las apps lo muestran como
 * texto, nunca como HTML (Diseno 06, seccion 10).
 *
 * - Unifica saltos de linea (\r\n -> \n).
 * - Elimina caracteres de control invisibles (se conservan \n y \t).
 * - Maximo 2 lineas en blanco seguidas.
 * - Quita espacios al inicio y al final.
 */
public final class PlainText {

	private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}&&[^\\n\\t]]");
	private static final Pattern MANY_BLANK_LINES = Pattern.compile("\\n{3,}");

	private PlainText() {
	}

	/** Texto limpio, o null si queda vacio. */
	public static String clean(String text) {
		if (text == null) {
			return null;
		}
		String unified = text.replace("\r\n", "\n").replace('\r', '\n');
		String withoutControl = CONTROL.matcher(unified).replaceAll("");
		String compact = MANY_BLANK_LINES.matcher(withoutControl).replaceAll("\n\n").strip();
		return compact.isEmpty() ? null : compact;
	}

}
