package org.example.achat.product.api;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.servers.Server;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI metadata for the product catalog service.
 *
 * <p>Direct OpenAPI JSON: {@code http://localhost:8082/v3/api-docs}
 * <br>Aggregated through the gateway: {@code http://localhost:8080/api/product/v3/api-docs}</p>
 */
@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "Product Service API",
                version = "1.0.0",
                description = "Product catalog and product category management (Spring Boot 4 / Springdoc 3.1.0). "
                        + "All operations are currently unauthenticated; the bearer token in the Postman "
                        + "collection is a placeholder for the future security layer."
        ),
        servers = {
                @Server(url = "http://localhost:8082", description = "Direct product-service"),
                @Server(url = "http://localhost:8080", description = "API gateway (use /api/produits and /api/categories-produits)")
        },
        tags = {
                @Tag(name = "Products", description = "CRUD operations on products (/produits)"),
                @Tag(name = "Product categories", description = "CRUD operations on product categories (/categories-produits)")
        }
)
public class ApiDocumentationConfiguration {
}
