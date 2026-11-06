package co.gymplatform.shared.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Descripcion general de la API para OpenAPI / Swagger UI (Diseno 08).
 * Solo se publica cuando springdoc esta encendido (perfil local).
 * "Authorize" en Swagger UI pide el token de acceso de POST /api/v1/auth/login.
 */
@Configuration
public class OpenApiConfig {

	static final String BEARER = "bearerAuth";

	@Bean
	OpenAPI gymPlatformOpenApi() {
		return new OpenAPI()
				.info(new Info().title("Plataforma para gimnasios – API").version("v1")
						.description("API REST única para la app móvil, la web y el panel. Errores en formato "
								+ "Problem Details (RFC 9457) con un campo \"code\" estable. Solo datos ficticios en desarrollo."))
				.components(new Components().addSecuritySchemes(BEARER, new SecurityScheme()
						.type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")
						.description("Token de acceso de POST /api/v1/auth/login (dura 15 minutos).")))
				.addSecurityItem(new SecurityRequirement().addList(BEARER));
	}

}
