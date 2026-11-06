package co.gymplatform.gymmanagement.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/**
 * Indicadores que aporta cada modulo al tablero (Diseno 08, seccion 7).
 * gymmanagement define la interfaz; la implementan memberships y classes.
 * Solo conteos y porcentajes: nunca datos de personas.
 */
public interface DashboardContributor {

	/** Claves estables en camelCase; valores numericos, listas de conteos o null. */
	Map<String, Object> metrics(DashboardScope scope);

	/**
	 * branchId nulo = todo el gimnasio. since/now: ventana de 30 dias.
	 * today: dia del gimnasio. expiringSoonDays: de la configuracion.
	 */
	record DashboardScope(UUID branchId, Instant since, Instant now, LocalDate today, int expiringSoonDays) {
	}

}
