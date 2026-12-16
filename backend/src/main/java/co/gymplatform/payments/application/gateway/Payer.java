package co.gymplatform.payments.application.gateway;

/**
 * Datos del comprador que se envian a la pasarela para que pueda procesar el
 * pago (decision del 2026-12-14): correo y nombre de la cuenta, y el telefono
 * solo si la persona lo registro. Nunca el documento.
 *
 * @param phone puede ser nulo: la persona lo escribe en la pagina de la pasarela
 */
public record Payer(String email, String fullName, String phone) {

	/** No se imprimen datos personales en los registros. */
	@Override
	public String toString() {
		return "Payer[***]";
	}

}
