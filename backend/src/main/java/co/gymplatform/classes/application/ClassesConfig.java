package co.gymplatform.classes.application;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Configuracion del modulo de clases: las tareas programadas. Las reglas
 * (dias, horas, limites) estan en la configuracion del gimnasio: ClassRules.
 */
@Configuration
@EnableScheduling
public class ClassesConfig {
}
