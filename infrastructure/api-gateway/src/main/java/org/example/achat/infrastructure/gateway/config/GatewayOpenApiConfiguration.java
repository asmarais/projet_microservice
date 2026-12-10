package org.example.achat.infrastructure.gateway.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.servers.Server;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI metadata for the gateway's own (reactive) Swagger UI.
 *
 * <p>The gateway serves its own spec at {@code http://localhost:8080/v3/api-docs}
 * and its UI at {@code http://localhost:8080/swagger-ui.html}. Per-service specs are
 * proxied under {@code /api/<service>/v3/api-docs} (see config-repo/api-gateway.yml).</p>
 */
@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "API Gateway - Documentation Hub",
                version = "1.0.0",
                description = "Entry point of the Achat microservices platform. "
                        + "Business routes use /api/**. OpenAPI documents of the six business services "
                        + "are exposed at /api/product/v3/api-docs, /api/inventory/v3/api-docs, "
                        + "/api/supplier/v3/api-docs, /api/user/v3/api-docs, "
                        + "/api/procurement/v3/api-docs and /api/payment/v3/api-docs. "
                        + "Authentication is not enforced; the bearer token in the Postman "
                        + "collection is a placeholder."
        ),
        servers = @Server(url = "http://localhost:8080", description = "API gateway")
)
public class GatewayOpenApiConfiguration {
}
