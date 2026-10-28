package co.gymplatform.gymmanagement.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import co.gymplatform.TestcontainersConfiguration;
import co.gymplatform.gymmanagement.domain.Branch;
import co.gymplatform.gymmanagement.domain.BranchStatus;

/**
 * Pruebas de integracion contra PostgreSQL 18 real (Testcontainers).
 * @Transactional deshace los cambios al final de cada prueba,
 * asi cada prueba empieza con la tabla vacia.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class BranchRepositoryTests {

	@Autowired
	private BranchRepository repository;

	@Test
	void guardaUnaSedeYGeneraUnUuidVersion7() {
		Branch saved = repository.saveAndFlush(
				new Branch("Sede Prueba", "sede-prueba", "Calle 1 # 2-3", "Ciudad Demo", null));

		assertThat(saved.getId()).isNotNull();
		assertThat(saved.getId().version()).isEqualTo(7);
		assertThat(saved.getStatus()).isEqualTo(BranchStatus.ACTIVE);
		assertThat(saved.getCreatedAt()).isNotNull();
		assertThat(repository.findById(saved.getId())).hasValueSatisfying(
				found -> assertThat(found.getName()).isEqualTo("Sede Prueba"));
	}

	@Test
	void listaSoloSedesActivasOrdenadasPorNombre() {
		repository.save(new Branch("Sede Sur", "sede-sur", null, null, null));
		repository.save(new Branch("Sede Centro", "sede-centro", null, null, null));
		Branch inactiva = new Branch("Sede Cerrada", "sede-cerrada", null, null, null);
		inactiva.deactivate();
		repository.save(inactiva);
		repository.flush();

		List<Branch> activas = repository.findAllByStatusOrderByNameAsc(BranchStatus.ACTIVE);

		assertThat(activas).extracting(Branch::getName).containsExactly("Sede Centro", "Sede Sur");
	}

	@Test
	void laBaseDeDatosRechazaNombresDuplicadosSinImportarMayusculas() {
		repository.saveAndFlush(new Branch("Sede Norte", "sede-norte", null, null, null));

		assertThatThrownBy(() -> repository.saveAndFlush(
				new Branch("sede norte", "otro-slug", null, null, null)))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void laEntidadRechazaDatosInvalidosAntesDeLlegarALaBaseDeDatos() {
		assertThatThrownBy(() -> new Branch("   ", "sede-vacia", null, null, null))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Branch("Sede Mala", "Sede Mala", null, null, null))
				.isInstanceOf(IllegalArgumentException.class);
	}

}
