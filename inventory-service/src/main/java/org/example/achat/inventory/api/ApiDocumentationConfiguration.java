package org.example.achat.inventory.api;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.servers.Server;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI metadata for the inventory service.
 *
 * <p>Direct OpenAPI JSON: {@code http://localhost:8083/v3/api-docs}
 * <br>Through the gateway: {@code http://localhost:8080/api/inventory/v3/api-docs}</p>
 */
@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "Inventory Service API",
                version = "1.0.0",
                description = "Stock levels and product-to-stock assignments. "
                        + "Operations are unauthenticated; the bearer token in the Postman collection "
                        + "is a placeholder only."
        ),
        servers = {
                @Server(url = "http://localhost:8083", description = "Direct inventory-service"),
                @Server(url = "http://localhost:8080", description = "API gateway (use /api/stocks)")
        },
        tags = {
                @Tag(name = "Stocks", description = "CRUD operations on stocks (/stocks)"),
                @Tag(name = "Stock assignments", description = "Assign a product reference to a stock")
        }
)
public class ApiDocumentationConfiguration {
}
