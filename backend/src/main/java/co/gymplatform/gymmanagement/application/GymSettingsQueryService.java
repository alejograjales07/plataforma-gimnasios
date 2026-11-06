package co.gymplatform.gymmanagement.application;

import java.time.ZoneId;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.gymmanagement.domain.GymRules;
import co.gymplatform.gymmanagement.domain.GymSettings;
import co.gymplatform.gymmanagement.infrastructure.GymSettingsRepository;

/**
 * Servicio PUBLICO con la configuracion del gimnasio que otros modulos necesitan.
 */
@Service
public class GymSettingsQueryService {

	private final GymSettingsRepository gymSettingsRepository;
	private final ZoneId defaultZone;
	private final String defaultName;

	public GymSettingsQueryService(GymSettingsRepository gymSettingsRepository,
			@Value("${gym.default-timezone}") String defaultTimezone,
			@Value("${gym.default-name:Gimnasio}") String defaultName) {
		this.gymSettingsRepository = gymSettingsRepository;
		this.defaultZone = ZoneId.of(defaultTimezone);
		this.defaultName = defaultName;
	}

	/** Zona horaria del gimnasio; la configurada por defecto si aun no existe gym_settings. */
	@Transactional(readOnly = true)
	public ZoneId gymZone() {
		return gymSettingsRepository.findSingleton().map(GymSettings::zoneId).orElse(defaultZone);
	}

	/** Nombre con el que firma el gimnasio (por ejemplo, sus noticias). */
	@Transactional(readOnly = true)
	public String gymName() {
		return gymSettingsRepository.findSingleton().map(GymSettings::getName).orElse(defaultName);
	}

	/**
	 * Reglas de clases y recepcion (las de la migracion si aun no existe
	 * gym_settings). Dentro de una transaccion la fila se lee una sola vez.
	 */
	@Transactional(readOnly = true)
	public GymRules rules() {
		return gymSettingsRepository.findSingleton().map(GymSettings::rules).orElse(GymRules.DEFAULTS);
	}

	/** Dias de gracia despues del vencimiento (0 si aun no existe gym_settings). */
	@Transactional(readOnly = true)
	public int graceDays() {
		return gymSettingsRepository.findSingleton().map(GymSettings::getGraceDays).orElse(0);
	}

}
