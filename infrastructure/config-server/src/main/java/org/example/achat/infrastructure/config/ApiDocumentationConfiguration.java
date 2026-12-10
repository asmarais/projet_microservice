package org.example.achat.infrastructure.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.servers.Server;
import org.springframework.context.annotation.Configuration;

/** OpenAPI metadata for the Spring Cloud Config Server REST API (port 8888). */
@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "Config Server API",
                version = "1.0.0",
                description = "Centralized configuration endpoints used by the Achat microservices. "
                        + "Direct OpenAPI JSON: http://localhost:8888/v3/api-docs."
        ),
        servers = @Server(url = "http://localhost:8888", description = "Direct config-server")
)
public class ApiDocumentationConfiguration {
}
