package com.relic.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
@ConditionalOnProperty(name = "springdoc.api-docs.enabled", havingValue = "true", matchIfMissing = true)
public class OpenApiConfig {

    private static final String BEARER_SCHEME_NAME = "bearerAuth";

    @Bean
    OpenAPI relicOpenApi() {
        return new OpenAPI()
                // Server tương đối "/" → Swagger "Try it out" dùng đúng scheme + host của trang
                // (HTTPS qua reverse proxy), tránh mixed-content "Failed to fetch".
                .servers(List.of(new Server().url("/").description("Current host")))
                .info(new Info()
                        .title("RELIC API")
                        .version("v1")
                        .description("REST API for the RELIC collectible commerce backend. "
                                + "Log in via POST /api/v1/auth/login and paste the JWT access token into Authorize."))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME_NAME))
                .components(new Components()
                        .addSecuritySchemes(BEARER_SCHEME_NAME, new SecurityScheme()
                                .name(BEARER_SCHEME_NAME)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("JWT Bearer access token returned by /api/v1/auth/login")));
    }
}
