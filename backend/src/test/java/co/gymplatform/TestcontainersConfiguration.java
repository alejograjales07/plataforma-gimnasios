package co.gymplatform;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import co.gymplatform.identity.application.BreachedPasswordChecker;

/**
 * Configuracion comun a todas las pruebas de integracion. Todas la importan,
 * asi Spring reutiliza un unico contexto y un unico contenedor.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

	/** Unica contrasena que el verificador simulado considera filtrada. */
	public static final String KNOWN_BREACHED_PASSWORD = "contraseña filtrada de prueba";

	@Bean
	@ServiceConnection
	PostgreSQLContainer postgresContainer() {
		return new PostgreSQLContainer(DockerImageName.parse("postgres:18"));
	}

	/**
	 * Reemplaza al servicio real Pwned Passwords: las pruebas no dependen de
	 * internet y pueden simular una contrasena filtrada.
	 */
	@Bean
	@Primary
	BreachedPasswordChecker testBreachedPasswordChecker() {
		return KNOWN_BREACHED_PASSWORD::equals;
	}

	/** Los correos de las pruebas se guardan en memoria; no se envia nada. */
	@Bean
	@Primary
	RecordingEmailSender recordingEmailSender() {
		return new RecordingEmailSender();
	}

}
