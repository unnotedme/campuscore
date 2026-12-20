package com.campuscore.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** API-01: interactive REST documentation at /swagger-ui.html, machine-readable at /v3/api-docs. */
@Configuration
public class OpenApiConfig {
    @Bean
    OpenAPI campusCoreOpenApi() {
        return new OpenAPI()
                .info(new Info().title("CampusCore API").version("0.2.0")
                        .description("Student information system REST API. Sign in with POST /api/auth/login, then press "
                                + "Authorize and paste the token. Business-rule violations return 422 with rule IDs."))
                .components(new Components().addSecuritySchemes("bearer",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("bearer"));
    }
}
