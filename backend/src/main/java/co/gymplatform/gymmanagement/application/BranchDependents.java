package co.gymplatform.gymmanagement.application;

import java.util.Map;
import java.util.UUID;

/**
 * Lo que OTROS modulos tienen comprometido en una sede (Diseno 08, seccion 4).
 *
 * gymmanagement define esta interfaz y la usa al desactivar una sede; la
 * implementan los modulos que dependen de las sedes (por ejemplo, clases).
 * Asi gymmanagement no depende de ellos y no se crean ciclos entre modulos.
 */
public interface BranchDependents {

	/**
	 * Cuantas cosas FUTURAS de la sede se cancelarian (toCancel) y cuantas se
	 * conservan para cuando la sede se reactive (kept). Claves estables en camelCase.
	 */
	Impact impact(UUID branchId);

	/**
	 * Cancela lo futuro de la sede con ese motivo, dentro de la transaccion de
	 * quien desactiva (que ya valido los permisos). Devuelve lo que cancelo.
	 */
	Map<String, Integer> cancelForDeactivation(UUID branchId, UUID actorId, String reason);

	record Impact(Map<String, Integer> toCancel, Map<String, Integer> kept) {
	}

}
