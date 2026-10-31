package co.gymplatform.identity.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Comando de instalacion. Solo se activa si al arrancar se indica:
 *   --gym.bootstrap.grant-gym-admin=correo@ejemplo.com
 * Sin ese argumento, este componente ni siquiera se crea.
 */
@Component
@ConditionalOnProperty(name = "gym.bootstrap.grant-gym-admin")
public class GymAdminBootstrapRunner implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(GymAdminBootstrapRunner.class);

	private final GymAdminBootstrapService bootstrapService;
	private final Environment environment;

	public GymAdminBootstrapRunner(GymAdminBootstrapService bootstrapService, Environment environment) {
		this.bootstrapService = bootstrapService;
		this.environment = environment;
	}

	@Override
	public void run(ApplicationArguments args) {
		String email = environment.getProperty("gym.bootstrap.grant-gym-admin", "");
		switch (bootstrapService.grantFirstGymAdmin(email)) {
			case GRANTED -> log.warn("INSTALACION: se asigno el rol GYM_ADMIN a la cuenta indicada.");
			case ADMIN_ALREADY_EXISTS -> log.warn(
					"INSTALACION: ya existe un GYM_ADMIN; no se hizo ningun cambio. Los siguientes administradores se asignan desde el panel.");
			case USER_NOT_FOUND -> log.error("INSTALACION: no existe una cuenta con ese correo. Registrala primero.");
			case USER_NOT_ACTIVE -> log.error("INSTALACION: la cuenta no tiene el correo verificado. Verificalo primero.");
		}
	}

}
