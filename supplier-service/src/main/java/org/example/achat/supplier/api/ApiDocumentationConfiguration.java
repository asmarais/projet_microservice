package org.example.achat.supplier.api;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.servers.Server;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI metadata for the supplier service.
 *
 * <p>Direct OpenAPI JSON: {@code http://localhost:8084/v3/api-docs}
 * <br>Through the gateway: {@code http://localhost:8080/api/supplier/v3/api-docs}</p>
 */
@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "Supplier Service API",
                version = "1.0.0",
                description = "Supplier master data and activity sectors. "
                        + "Operations are unauthenticated; the bearer token in the Postman collection "
                        + "is a placeholder only."
        ),
        servers = {
                @Server(url = "http://localhost:8084", description = "Direct supplier-service"),
                @Server(url = "http://localhost:8080", description = "API gateway (use /api/fournisseurs and /api/secteurs-activite)")
        },
        tags = {
                @Tag(name = "Suppliers", description = "CRUD operations on suppliers (/fournisseurs)"),
                @Tag(name = "Activity sectors", description = "CRUD operations on activity sectors (/secteurs-activite)")
        }
)
public class ApiDocumentationConfiguration {
}
