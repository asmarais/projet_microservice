package org.example.achat.payment.api;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.servers.Server;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI metadata for the payment service.
 *
 * <p>Direct OpenAPI JSON: {@code http://localhost:8087/v3/api-docs}
 * <br>Through the gateway: {@code http://localhost:8080/api/payment/v3/api-docs}</p>
 */
@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "Payment Service API",
                version = "1.0.0",
                description = "Invoice settlements, recovery rate and revenue reporting. "
                        + "Operations are unauthenticated; the bearer token in the Postman collection "
                        + "is a placeholder only."
        ),
        servers = {
                @Server(url = "http://localhost:8087", description = "Direct payment-service"),
                @Server(url = "http://localhost:8080", description = "API gateway (use /api/reglements or /api/facture/pourcentageRecouvrement)")
        },
        tags = {
                @Tag(name = "Settlements", description = "CRUD and reporting operations on settlements (/reglements)"),
                @Tag(name = "Recovery rate", description = "Recovery-rate calculation for a period")
        }
)
public class ApiDocumentationConfiguration {
}
