# Springdoc / OpenAPI API Documentation

This deliverable adds generated OpenAPI 3 documentation and Swagger UI to every Java service in the
Achat microservices project, exposes each service's specification through the API gateway, and ships a
ready-to-use Postman collection.

## 1. Stack and version choice

| Component | Version |
|---|---|
| Java | 21 |
| Spring Boot | 4.0.9 |
| Spring Cloud | 2025.1.4 |
| Springdoc (servlet / MVC services) | `org.springdoc:springdoc-openapi-starter-webmvc-ui:3.1.0` |
| Springdoc (reactive API gateway) | `org.springdoc:springdoc-openapi-starter-webflux-ui:3.1.0` |

Version note: the assignment suggested `3.0.1`, but that version was **not present** in the local
Maven repository. The newest locally available springdoc line was **3.1.0**
(`springdoc-openapi-starter-webmvc-ui` 3.0.2 and 3.1.0 were cached; `product-service/pom.xml` was
already pinned to 3.1.0), so 3.1.0 was adopted consistently for all modules. The WebFlux UI artifact
was resolved from Maven Central during the compile validation (it is now in the local repository).
3.1.0 is the Boot 4 / Spring Framework 7 compatible line.

## 2. Chosen approach (one coherent scheme)

1. Every servlet service keeps springdoc's **default paths**: OpenAPI JSON at `/v3/api-docs` and
   Swagger UI at `/swagger-ui.html` (redirecting to `/swagger-ui/index.html`). No service-specific
   `springdoc.api-docs.path` override was introduced, so all proxy rules are identical.
2. The gateway adds the **WebFlux** springdoc UI starter and therefore serves its own UI and
   OpenAPI document locally at `/swagger-ui.html` and `/v3/api-docs`. No gateway route was added for
   those two paths — a route would shadow the gateway's own local handler. This is the gateway's
   documentation hub; its description lists all proxied service specs.
3. Six gateway routes (ids `docs-*-service`, **order `-5`**) expose the per-service specifications
   under `/api/<service>/v3/api-docs/**`. Their negative order makes them more specific than the
   existing monolith fallback (`Path=/api/**`, order `0`); no business route was modified.
   The filter is `StripPrefix=2`, which removes `/api/<service>` and leaves exactly
   `/v3/api-docs[/swagger-config]` for the downstream service. (With `StripPrefix=1` the downstream
   path would incorrectly become `/<service>/v3/api-docs`.)
4. API metadata is declared in Java (`@OpenAPIDefinition` in a new `ApiDocumentationConfiguration`
   class per service) instead of changing config-server YAML files that belong to other work.
   Controllers received only annotation additions (`@Tag`, `@Operation`); no endpoint logic changed.

## 3. Exact documentation URLs

### Business services

| Service | Port | Direct OpenAPI JSON | Direct Swagger UI | OpenAPI JSON via gateway |
|---|---:|---|---|---|
| product-service | 8082 | `http://localhost:8082/v3/api-docs` | `http://localhost:8082/swagger-ui.html` | `http://localhost:8080/api/product/v3/api-docs` |
| inventory-service | 8083 | `http://localhost:8083/v3/api-docs` | `http://localhost:8083/swagger-ui.html` | `http://localhost:8080/api/inventory/v3/api-docs` |
| supplier-service | 8084 | `http://localhost:8084/v3/api-docs` | `http://localhost:8084/swagger-ui.html` | `http://localhost:8080/api/supplier/v3/api-docs` |
| user-service | 8085 | `http://localhost:8085/v3/api-docs` | `http://localhost:8085/swagger-ui.html` | `http://localhost:8080/api/user/v3/api-docs` |
| procurement-service | 8086 | `http://localhost:8086/v3/api-docs` | `http://localhost:8086/swagger-ui.html` | `http://localhost:8080/api/procurement/v3/api-docs` |
| payment-service | 8087 | `http://localhost:8087/v3/api-docs` | `http://localhost:8087/swagger-ui.html` | `http://localhost:8080/api/payment/v3/api-docs` |

The springdoc "swagger-config" resource is available through the same routes, e.g.
`http://localhost:8080/api/product/v3/api-docs/swagger-config`.

### Gateway and infrastructure

| Component | Port | OpenAPI JSON | Swagger UI |
|---|---:|---|---|
| api-gateway | 8080 | `http://localhost:8080/v3/api-docs` | `http://localhost:8080/swagger-ui.html` |
| config-server | 8888 | `http://localhost:8888/v3/api-docs` | `http://localhost:8888/swagger-ui.html` |
| discovery-server (Eureka) | 8761 | `http://localhost:8761/v3/api-docs` | `http://localhost:8761/swagger-ui.html` |

Eureka's own REST resources are Jersey-based; the generated document for the discovery server mainly
covers Spring MVC/management endpoints. This is expected and does not affect the business APIs.

## 4. Files created / changed

**POMs** (springdoc dependency + version property):
`product-service/pom.xml` (already had springdoc 3.1.0; left as-is),
`inventory-service/pom.xml`, `supplier-service/pom.xml`, `user-service/pom.xml`,
`procurement-service/pom.xml`, `payment-service/pom.xml`,
`infrastructure/api-gateway/pom.xml`, `infrastructure/config-server/pom.xml`,
`infrastructure/discovery-server/pom.xml`.

**OpenAPI configuration classes** (new, except product-service's existing one which was extended):

- `product-service/.../product/api/ApiDocumentationConfiguration.java`
- `inventory-service/.../inventory/api/ApiDocumentationConfiguration.java`
- `supplier-service/.../supplier/api/ApiDocumentationConfiguration.java`
- `user-service/.../user/api/ApiDocumentationConfiguration.java`
- `procurement-service/.../procurement/api/ApiDocumentationConfiguration.java`
- `payment-service/.../payment/api/ApiDocumentationConfiguration.java`
- `infrastructure/api-gateway/.../gateway/config/GatewayOpenApiConfiguration.java`
- `infrastructure/config-server/.../config/ApiDocumentationConfiguration.java`
- `infrastructure/discovery-server/.../discovery/config/ApiDocumentationConfiguration.java`

**Controller annotations** (`@Tag` on the class, `@Operation` on endpoints) were added to the
product, category, stock, supplier, activity-sector, operator, invoice, internal-invoice, settlement,
recovery-rate and internal-settlement controllers. These are metadata-only edits.

**Gateway routing**: `config-repo/api-gateway.yml` — six documentation-only routes added with order
`-5`. All pre-existing business routes and the monolith fallback are unchanged.

**Postman**: `postman/Achat-Microservices.postman_collection.json`.

## 5. Postman collection

- File: `postman/Achat-Microservices.postman_collection.json` (Postman Collection v2.1 schema).
- Variables: `gatewayUrl` = `http://localhost:8080`, plus `productUrl`, `inventoryUrl`, `supplierUrl`,
  `userUrl`, `procurementUrl`, `paymentUrl` for direct service calls.
- Collection-level authorization is a **bearer token referencing `{{bearerToken}}`**. This is an
  explicit **placeholder**: authentication/authorization is not implemented in these services, and
  the header currently neither grants nor restricts access.
- Seven folders / 63 requests: `00 - Documentation` (16 Swagger/OpenAPI URLs),
  `01 - Product Service`, `02 - Inventory Service`, `03 - Supplier Service`,
  `04 - User Service`, `05 - Procurement Service`, `06 - Payment Service`.
- Notable examples: product list/create; stock list and product-to-stock assignment; supplier
  list/create; operator list/create; invoice list/create/cancel/assign/payment-eligibility/total;
  settlement list/create; recovery rate; revenue. Internal endpoints
  (`/internal/v1/invoices/...`, `/internal/v1/settlements/revenue`) use direct service URLs because
  no gateway business route forwards to `/internal/**`.

### Using / regenerating / exporting

1. Import the JSON file into Postman (`Import` → select the file). Select any request to send it.
2. To refresh the API definitions after controller changes, open a service's Swagger UI (URLs above)
   or download its spec, e.g.:
   `curl -o product-openapi.json http://localhost:8080/api/product/v3/api-docs`
3. Postman can generate a starter collection from a spec (`Import` → `Link/File` → paste the
   `/v3/api-docs` URL or upload the downloaded JSON). The committed collection is **curated**:
   gateway-prefixed URLs, direct-service fallbacks, example bodies and the bearer-token note were
   added manually, so re-importing a raw spec replaces those conventions. To export, use
   `...` (collection menu) → `Export` → Collection v2.1 and save over the file above.

## 6. Validation evidence

Compile validation (no full test suites run, because some tests start servers on fixed ports):

```
mvn -f <module>/pom.xml -DskipTests compile
```

| Module | Result |
|---|---|
| product-service | `EXIT=0` |
| inventory-service | `EXIT=0` |
| supplier-service | `EXIT=0` |
| user-service | `EXIT=0` |
| procurement-service | `EXIT=0` |
| payment-service | `EXIT=0` |
| infrastructure/api-gateway | `EXIT=0` |
| infrastructure/config-server | `EXIT=0` |
| infrastructure/discovery-server | `EXIT=0` |

Additional checks:

- Postman collection parsed successfully with PowerShell `ConvertFrom-Json` (7 folders).
- `config-repo/api-gateway.yml` parsed successfully with PyYAML: 17 routes total, 10 pre-existing
  business/fallback routes unchanged plus 6 new documentation routes (order `-5`).
- Maven used: `C:\Users\HP\.m2\wrapper\dists\apache-maven-3.10.0-bin\39q0qgmngdu329psje7bjgne79\apache-maven-3.10.0\bin\mvn.cmd`.

**Live runtime probe (representative service).** `procurement-service` was started
on an alternate port (`18086`) with `spring-boot:run` and probed over HTTP:

```
GET http://localhost:18086/v3/api-docs
    -> 200, openapi=3.1.0, title="Procurement Service API", 8 paths
    (includes /facture/add-facture, /facture/cancel-facture/{facture-id},
     /internal/v1/invoices/{invoiceId}/payment-eligibility, ...)
GET http://localhost:18086/swagger-ui.html
    -> 200, redirected to /swagger-ui/index.html
```

Evidence: `monitoring/evidence/springdoc-live-probe.txt` and
`monitoring/evidence/logs/procurement-swagger-probe.log`. The probe process was
stopped afterwards; the main stack was not disturbed.

## 7. Caveats

- Live verification was performed for one representative service (procurement, above). Rendering
  every UI and following all proxied specs would require restarting all services on their fixed
  ports, so the remaining URLs and route filters were verified statically (YAML parse, route order
  analysis and compilation). Gateway doc routes in `config-repo/` are served by the Git-backed
  Config Server only after that configuration is committed on `main`; until then a locally running
  Gateway keeps its previously served routes.
- Gateway-proxied specifications require each service to be registered in Eureka under the uppercase
  IDs used in the routes. Direct URLs work without the gateway.
- The `servers` entries in each OpenAPI document list both the direct service port and the gateway;
  "Try it out" from a service's own UI therefore targets the direct service, while the Postman
  collection uses the gateway by default.
- No health endpoint was added or made a prerequisite for the documentation.
