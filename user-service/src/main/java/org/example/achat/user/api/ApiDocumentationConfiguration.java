package org.example.achat.user.api;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.servers.Server;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI metadata for the operator/user service.
 *
 * <p>Direct OpenAPI JSON: {@code http://localhost:8085/v3/api-docs}
 * <br>Through the gateway: {@code http://localhost:8080/api/user/v3/api-docs}</p>
 */
@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "User Service API",
                version = "1.0.0",
                description = "Internal operator profiles. This service is not an authentication authority. "
                        + "Operations are unauthenticated; the bearer token in the Postman collection "
                        + "is a placeholder only."
        ),
        servers = {
                @Server(url = "http://localhost:8085", description = "Direct user-service"),
                @Server(url = "http://localhost:8080", description = "API gateway (use /api/operateurs)")
        },
        tags = {
                @Tag(name = "Operators", description = "CRUD operations on operators (/operateurs)")
        }
)
public class ApiDocumentationConfiguration {
}
