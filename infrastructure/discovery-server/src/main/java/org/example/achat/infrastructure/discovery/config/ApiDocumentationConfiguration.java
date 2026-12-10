package org.example.achat.infrastructure.discovery.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.servers.Server;
import org.springframework.context.annotation.Configuration;

/** OpenAPI metadata for the Eureka discovery server (port 8761). */
@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "Discovery Server API",
                version = "1.0.0",
                description = "Netflix Eureka registry used by the Achat microservices. "
                        + "Direct OpenAPI JSON: http://localhost:8761/v3/api-docs. "
                        + "Eureka's own endpoints are Jersey resources, so the generated document "
                        + "mainly covers the Spring MVC management endpoints."
        ),
        servers = @Server(url = "http://localhost:8761", description = "Direct discovery-server")
)
public class ApiDocumentationConfiguration {
}
