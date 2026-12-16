package co.gymplatform.payments.application.gateway;

import java.text.NumberFormat;
import java.util.Locale;

import org.springframework.web.util.HtmlUtils;

/**
 * HTML sencillo de las paginas de pago. Sin scripts ni recursos externos:
 * solo estilos en linea.
 */
public final class CheckoutPages {

	private CheckoutPages() {
	}

	public static String page(String title, String content) {
		return """
				<!DOCTYPE html>
				<html lang="es">
				<head>
				<meta charset="utf-8">
				<meta name="viewport" content="width=device-width, initial-scale=1">
				<title>%s</title>
				<style>
				body { font-family: system-ui, sans-serif; max-width: 28rem; margin: 3rem auto; padding: 0 1rem; color: #1b1b1b; }
				h1 { font-size: 1.4rem; }
				.valor { font-size: 2rem; font-weight: 700; margin: 1rem 0; }
				.aviso { background: #fff4d6; padding: .6rem .8rem; border-radius: .4rem; }
				button { display: block; width: 100%%; padding: .9rem; margin: .6rem 0; border: 0; border-radius: .4rem;
				         font-size: 1rem; cursor: pointer; }
				.aprobar { background: #1d7a46; color: #fff; }
				.rechazar { background: #e8e8e8; color: #1b1b1b; }
				</style>
				</head>
				<body>
				<h1>%s</h1>
				%s
				</body>
				</html>
				""".formatted(escape(title), escape(title), content);
	}

	/** Mensaje de una sola linea (orden vencida, pago aprobado...). */
	public static String message(String title, String text) {
		return page(title, "<p>" + escape(text) + "</p>");
	}

	/** Escapa solo los caracteres especiales de HTML; las tildes quedan tal cual (pagina en UTF-8). */
	public static String escape(String text) {
		return text == null ? "" : HtmlUtils.htmlEscape(text, "UTF-8");
	}

	/** 90000 -> "90.000". */
	public static String money(long amountCop) {
		return NumberFormat.getIntegerInstance(Locale.forLanguageTag("es-CO")).format(amountCop);
	}

}
