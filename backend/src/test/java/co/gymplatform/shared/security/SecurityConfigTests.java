package co.gymplatform.shared.security;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import org.springframework.web.context.WebApplicationContext;

import co.gymplatform.TestcontainersConfiguration;

/**
 * Verifica la politica "cerrado por defecto" y el formato de los errores
 * de seguridad. MockMvc se construye con springSecurity() para que las
 * peticiones atraviesen los filtros de seguridad reales.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class SecurityConfigTests {

	@Autowired
	private WebApplicationContext context;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
	}

	@Test
	void elEndpointDeSaludEsPublico() throws Exception {
		mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
	}

	@Test
	void consultarSedesEsPublico() throws Exception {
		mockMvc.perform(get("/api/v1/branches")).andExpect(status().isOk());
	}

	@Test
	void modificarSedesSinAutenticarseResponde401EnProblemDetails() throws Exception {
		mockMvc.perform(post("/api/v1/branches").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
				.andExpect(jsonPath("$.instance").value("/api/v1/branches"));
	}

	@Test
	void unaRutaNoDeclaradaQuedaCerradaPorDefecto() throws Exception {
		mockMvc.perform(get("/api/v1/admin/usuarios"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
	}

	@Test
	void unaRutaPublicaInexistenteResponde404ConCodigoYMensajeNeutral() throws Exception {
		mockMvc.perform(get("/api/v1/branches/sede-centro/no-existe"))
				.andExpect(status().isNotFound())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.code").value("NOT_FOUND"))
				.andExpect(jsonPath("$.detail").value("El recurso solicitado no existe."));
	}

	@Test
	void unaDireccionMalFormadaResponde400NoUn401() throws Exception {
		// ".." codificado: intento de salirse de la ruta.
		mockMvc.perform(get("/api/v1/plans/%2e%2e/admin/plans"))
				.andExpect(status().isBadRequest())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST_PATH"));
		mockMvc.perform(get("/api/v1/plans;jsessionid=abc"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST_PATH"));
	}

	@Test
	void lasRespuestasIncluyenEncabezadosDeSeguridad() throws Exception {
		mockMvc.perform(get("/api/v1/branches"))
				.andExpect(header().string("X-Content-Type-Options", "nosniff"))
				.andExpect(header().string("X-Frame-Options", "DENY"))
				.andExpect(header().exists("Cache-Control"));
	}

}
