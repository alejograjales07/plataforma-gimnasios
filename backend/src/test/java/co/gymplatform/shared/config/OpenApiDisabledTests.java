package co.gymplatform.shared.config;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.TestcontainersConfiguration;

/** Fuera del perfil local la documentacion esta apagada y sus rutas no son publicas (Tarea 9.2). */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class OpenApiDisabledTests {

	@Autowired
	private WebApplicationContext context;

	@Test
	void fueraDelPerfilLocalNoSeExpone() throws Exception {
		MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		mockMvc.perform(get("/v3/api-docs")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/swagger-ui.html")).andExpect(status().isUnauthorized());
	}

}
