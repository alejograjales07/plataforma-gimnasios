package co.gymplatform.identity.application;

/**
 * Indica si una contrasena aparece en filtraciones de datos conocidas.
 * Es una interfaz para poder reemplazar el servicio real en las pruebas.
 */
public interface BreachedPasswordChecker {

	boolean isBreached(String password);

}
