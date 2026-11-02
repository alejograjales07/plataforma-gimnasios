package co.gymplatform.classes.application;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Configuracion del modulo de clases: sus reglas y las tareas programadas. */
@Configuration
@EnableScheduling
@EnableConfigurationProperties(ClassesProperties.class)
public class ClassesConfig {
}
