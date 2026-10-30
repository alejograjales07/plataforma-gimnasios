package co.gymplatform.gymmanagement.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.ZoneId;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.TestcontainersConfiguration;
import co.gymplatform.gymmanagement.domain.GymSettings;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class GymSettingsRepositoryTests {

	@Autowired
	private GymSettingsRepository repository;

	@Test
	void guardaYRecuperaLaConfiguracionUnica() {
		repository.saveAndFlush(new GymSettings("Gimnasio de Prueba", "America/Bogota"));

		assertThat(repository.findSingleton()).hasValueSatisfying(settings -> {
			assertThat(settings.getName()).isEqualTo("Gimnasio de Prueba");
			assertThat(settings.getCountryCode()).isEqualTo("CO");
			assertThat(settings.getCurrency()).isEqualTo("COP");
			assertThat(settings.zoneId()).isEqualTo(ZoneId.of("America/Bogota"));
		});
		assertThat(repository.count()).isEqualTo(1);
	}

	@Test
	void rechazaUnaZonaHorariaInexistente() {
		assertThatThrownBy(() -> new GymSettings("Gimnasio", "America/Ciudad_Inventada"))
				.isInstanceOf(RuntimeException.class);
	}

}
