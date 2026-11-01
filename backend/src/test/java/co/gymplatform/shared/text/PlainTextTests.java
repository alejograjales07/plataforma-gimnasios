package co.gymplatform.shared.text;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Limpieza de texto de usuarios (prueba unitaria). */
class PlainTextTests {

	@Test
	void quitaEspaciosYCaracteresDeControlPeroConservaSaltosDeLinea() {
		assertThat(PlainText.clean("  Hola\u0000 mundo\u0007\r\nlinea 2\t fin  ")).isEqualTo("Hola mundo\nlinea 2\t fin");
	}

	@Test
	void reduceMuchasLineasEnBlanco() {
		assertThat(PlainText.clean("a\n\n\n\n\nb")).isEqualTo("a\n\nb");
	}

	@Test
	void unTextoVacioQuedaNulo() {
		assertThat(PlainText.clean("   \r\n  ")).isNull();
		assertThat(PlainText.clean(null)).isNull();
	}

	@Test
	void elHtmlSeConservaComoTextoNoSeInterpreta() {
		// No se "limpia" el HTML: se guarda tal cual y las apps lo muestran como texto.
		assertThat(PlainText.clean("<b>fuerte</b>")).isEqualTo("<b>fuerte</b>");
	}

}
