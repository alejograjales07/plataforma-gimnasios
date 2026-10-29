package co.gymplatform.gymmanagement.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.TestcontainersConfiguration;
import co.gymplatform.gymmanagement.domain.Branch;
import co.gymplatform.gymmanagement.infrastructure.BranchRepository;

/**
 * Prueba de integracion del endpoint: peticion HTTP simulada (MockMvc)
 * que atraviesa controlador -> servicio -> repositorio -> PostgreSQL real.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class BranchControllerTests {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private BranchRepository branchRepository;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
	}

	@Test
	void devuelveLasSedesActivasOrdenadasYSinCamposInternos() throws Exception {
		branchRepository.save(new Branch("Sede Sur", "sede-sur", "Carrera 1", "Ciudad Demo", null));
		branchRepository.save(new Branch("Sede Centro", "sede-centro", "Calle 2", "Ciudad Demo", "+576000000"));
		Branch cerrada = new Branch("Sede Cerrada", "sede-cerrada", null, null, null);
		cerrada.deactivate();
		branchRepository.save(cerrada);
		branchRepository.flush();

		mockMvc.perform(get("/api/v1/branches"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(2))
				.andExpect(jsonPath("$[0].name").value("Sede Centro"))
				.andExpect(jsonPath("$[0].slug").value("sede-centro"))
				.andExpect(jsonPath("$[0].phone").value("+576000000"))
				.andExpect(jsonPath("$[1].name").value("Sede Sur"))
				// Campos internos que NO deben salir por la API:
				.andExpect(jsonPath("$[0].status").doesNotExist())
				.andExpect(jsonPath("$[0].createdAt").doesNotExist())
				.andExpect(jsonPath("$[0].updatedAt").doesNotExist());
	}

	@Test
	void devuelveUnaListaVaciaSiNoHaySedes() throws Exception {
		mockMvc.perform(get("/api/v1/branches"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(0));
	}

}
