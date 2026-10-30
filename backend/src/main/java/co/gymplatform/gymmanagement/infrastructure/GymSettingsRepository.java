package co.gymplatform.gymmanagement.infrastructure;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import co.gymplatform.gymmanagement.domain.GymSettings;

/**
 * Acceso a la tabla "gym_settings" (un unico registro por instalacion).
 */
public interface GymSettingsRepository extends JpaRepository<GymSettings, Short> {

	/** Devuelve la configuracion del gimnasio, si ya fue creada. */
	default Optional<GymSettings> findSingleton() {
		return findById(GymSettings.SINGLETON_ID);
	}

}
