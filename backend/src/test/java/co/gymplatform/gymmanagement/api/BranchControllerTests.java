package co.gymplatform.gymmanagement.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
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

	@Test
	void devuelveUnaSedeActivaPorSuSlug() throws Exception {
		branchRepository.saveAndFlush(new Branch("Sede Centro", "sede-centro", "Calle 2", "Ciudad Demo", null));

		mockMvc.perform(get("/api/v1/branches/sede-centro"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("Sede Centro"))
				.andExpect(jsonPath("$.address").value("Calle 2"));
	}

	@Test
	void respondeProblemDetails404SiLaSedeNoExiste() throws Exception {
		mockMvc.perform(get("/api/v1/branches/sede-inexistente"))
				.andExpect(status().isNotFound())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.status").value(404))
				.andExpect(jsonPath("$.title").value("Sede no encontrada"))
				.andExpect(jsonPath("$.code").value("BRANCH_NOT_FOUND"));
	}

	@Test
	void unaSedeInactivaRespondeIgualQueUnaInexistente() throws Exception {
		Branch cerrada = new Branch("Sede Cerrada", "sede-cerrada", null, null, null);
		cerrada.deactivate();
		branchRepository.saveAndFlush(cerrada);

		mockMvc.perform(get("/api/v1/branches/sede-cerrada"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("BRANCH_NOT_FOUND"));
	}

	@Test
	void unaRutaInexistenteTambienRespondeEnFormatoProblemDetails() throws Exception {
		mockMvc.perform(get("/api/v1/ruta-que-no-existe"))
				.andExpect(status().isNotFound())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.status").value(404));
	}

}
