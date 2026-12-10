package org.example.achat.procurement.api;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.servers.Server;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI metadata for the procurement (invoice) service.
 *
 * <p>Direct OpenAPI JSON: {@code http://localhost:8086/v3/api-docs}
 * <br>Through the gateway: {@code http://localhost:8080/api/procurement/v3/api-docs}</p>
 */
@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "Procurement Service API",
                version = "1.0.0",
                description = "Supplier invoice lifecycle: creation, cancellation, operator assignment, "
                        + "payment eligibility and totals. The /internal/v1/** endpoints are for "
                        + "service-to-service calls. Operations are unauthenticated; the bearer token "
                        + "in the Postman collection is a placeholder only."
        ),
        servers = {
                @Server(url = "http://localhost:8086", description = "Direct procurement-service"),
                @Server(url = "http://localhost:8080", description = "API gateway (use /api/facture)")
        },
        tags = {
                @Tag(name = "Invoices", description = "Public invoice operations (/facture)"),
                @Tag(name = "Internal invoice queries", description = "Payment eligibility and reporting totals")
        }
)
public class ApiDocumentationConfiguration {
}
