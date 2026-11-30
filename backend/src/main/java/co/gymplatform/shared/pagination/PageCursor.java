package co.gymplatform.shared.pagination;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.UUID;

import co.gymplatform.shared.error.BusinessRuleException;

/**
 * Cursor de paginacion (comunidad y bandeja de avisos): "fecha_id" del
 * ultimo elemento recibido. La pagina siguiente trae lo publicado ANTES de
 * ese punto. Asi no se repiten ni se saltan elementos aunque se publique
 * algo nuevo mientras se navega.
 */
public record PageCursor(Instant createdAt, UUID id) {

	public static final int PAGE_SIZE = 20;

	/** Nulo o vacio = primera pagina. */
	public static PageCursor parse(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		int separator = value.lastIndexOf('_');
		try {
			return new PageCursor(Instant.parse(value.substring(0, separator)),
					UUID.fromString(value.substring(separator + 1)));
		}
		catch (DateTimeParseException | IllegalArgumentException | StringIndexOutOfBoundsException ex) {
			throw new BusinessRuleException("INVALID_CURSOR", "Página no válida",
					"El indicador de página no es válido. Vuelve a cargar desde el inicio.");
		}
	}

	public String format() {
		return createdAt + "_" + id;
	}

}
