package co.gymplatform.shared.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Activa las tareas programadas de todos los modulos (clases,
 * notificaciones). Cada tarea se puede apagar con su propia propiedad
 * "scheduler-enabled"; las pruebas automaticas las apagan todas.
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
