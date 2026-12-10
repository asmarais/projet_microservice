# Load Balancing Report

## 1. Objective

Demonstrate Spring Cloud LoadBalancer with Eureka service discovery by running two independent Product Service instances under the same Eureka application name, routing requests through the API Gateway and through an existing OpenFeign caller, and verifying failover when one instance is stopped.

## 2. Architecture inspected

| Component | Finding |
|---|---|
| Discovery Server | `discovery-server`, Eureka on port 8761, retrieves `discovery-server.yml` from Config Server. Cloud BOM 2025.1.4, Boot 4.0.9. |
| Config Server | Port 8888, Git-backed local repository `config-repo`, branch `main`. |
| API Gateway | `api-gateway`, port 8080, Eureka client, explicit `spring-cloud-starter-loadbalancer` dependency, discovery locator disabled, explicit routes use `lb://SERVICE-NAME`. |
| OpenFeign | Callers declare service names, not URLs: `product-service`, `supplier-service`, `user-service`, `procurement-service`. Caller POMs include `spring-cloud-starter-loadbalancer`. |
| Ribbon | No Ribbon dependency or configuration found. Spring Cloud 2025.1.4 uses Spring Cloud LoadBalancer. |
| Product Service | Eureka client with `spring.application.name=product-service`; no Feign client and no load-balancer code change needed. |

Gateway Product routes from `config-repo/api-gateway.yml`:

```yaml
- id: product-service
  uri: lb://PRODUCT-SERVICE
  predicates:
    - Path=/api/produits/**
  filters:
    - StripPrefix=1

- id: category-service
  uri: lb://PRODUCT-SERVICE
  predicates:
    - Path=/api/categories-produits/**
  filters:
    - StripPrefix=1
```

OpenFeign example from `inventory-service`:

```java
@FeignClient(name = "product-service", path = "/produits")
public interface ProductClient {
    @GetMapping("/{productId}")
    ProductResponse getProduct(@PathVariable Long productId);
}
```

No hardcoded instance URL is present in any `@FeignClient`.

## 3. Implementation decisions

No source code or committed configuration changes were required for load balancing:

- Eureka, Gateway, and the caller services already use the correct service names.
- The Gateway already has `spring-cloud-starter-loadbalancer`.
- Inventory, Procurement, and Payment already have `spring-cloud-starter-loadbalancer` for OpenFeign.
- Product Service registers by its configured name `product-service`, which Eureka presents as `PRODUCT-SERVICE`.
- Two independent Product Service JVMs were launched from the same built jar with different ports and explicit instance IDs.

Unrelated microservices were not modified. Product Service source and `config-repo/product-service.yml` were left unchanged.

## 4. Runtime configuration and ports

| Process | Port | Instance ID / registration | Notes |
|---|---:|---|---|
| Config Server | 8888 | not an Eureka client | reads `config-repo` |
| Discovery Server | 8761 | `DISCOVERY-SERVER` | Eureka dashboard/API |
| API Gateway | 8080 | `API-GATEWAY` | routes to `lb://PRODUCT-SERVICE` |
| Product Service A | 8082 | `product-service:8082` | original process |
| Product Service B | 8092 | `product-service:8092` | independent process, same Eureka app name |
| Inventory Service | 8083 | `INVENTORY-SERVICE` | used only as an OpenFeign caller for verification |
| MySQL | 3306 | shared dev database | `product_db`, `inventory_db`; `createDatabaseIfNotExist=true` |

Both Product instances used the same MySQL URL and dependencies from committed Config Server configuration. They were started sequentially so Flyway migration ran once before the second instance validated the schema.

Per-instance command-line overrides:

```text
--server.port=8082 / 8092
--eureka.instance.instance-id=product-service:8082 / product-service:8092
--server.tomcat.accesslog.enabled=true
--server.tomcat.accesslog.directory=...\logs\product-8082 / product-8092
--server.tomcat.accesslog.prefix=product-8082_ / product-8092_
--server.tomcat.accesslog.pattern=%h %l %u %t "%r" %s %b %D %{local}p
```

The last field in each access-log line is the local port, so it directly identifies the instance that handled the request.

## 5. Verification evidence

Evidence files are stored under `load-balancing-evidence/`.

### 5.1 Eureka registration

`load-balancing-evidence/eureka-product-service.xml` shows two instances registered under `PRODUCT-SERVICE`:

```text
instanceId=product-service:8082 status=UP port=8082
instanceId=product-service:8092 status=UP port=8092
```

Screenshots:

- [`eureka-registration-final.png`](load-balancing-evidence/eureka-registration-final.png) — Eureka dashboard.
- [`eureka-product-service-detail.png`](load-balancing-evidence/eureka-product-service-detail.png) — Product Service registry detail.

Both Product Service startup logs also show successful registration:

```text
Registering application PRODUCT-SERVICE with eureka with status UP
DiscoveryClient_PRODUCT-SERVICE/product-service:8082 - registration status: 204
DiscoveryClient_PRODUCT-SERVICE/product-service:8092 - registration status: 204
```

### 5.2 Health

`load-balancing-evidence/health-status.txt` records:

```text
port 8082 HTTP 200
port 8092 HTTP 200
port 8083 HTTP 200
port 8080 HTTP 404   (Gateway has no /actuator/health endpoint exposed in this config)
```

Direct calls to `GET http://localhost:8082/actuator/health` and `GET http://localhost:8092/actuator/health` returned `{"status":"UP"}`. An early 503 was observed on 8092 while it was still starting; it became UP immediately after startup.

### 5.3 Gateway request distribution

Ten requests were sent to `http://localhost:8080/api/produits` while both instances were registered. All returned HTTP 200 (`distribution-requests.txt`).

Access-log evidence:

| Instance | `GET /produits` requests |
|---|---:|
| 8082 | 5 |
| 8092 | 6 |

The extra 8092 request is the initial smoke test before the ten-request batch. The ten-request batch therefore alternated 5 / 5 between the two instances, which is the expected Spring Cloud LoadBalancer round-robin behavior.

Example log lines:

```text
192.168.56.1 ... "GET /produits HTTP/1.1" 200 123 ... 8082
192.168.56.1 ... "GET /produits HTTP/1.1" 200 123 ... 8092
```

Full logs: `load-balancing-evidence/access-log-product-8082.txt` and `access-log-product-8092-original.txt`.

### 5.4 OpenFeign inter-service load balancing

Inventory Service was started on port 8083. Its `ProductClient` uses `@FeignClient(name = "product-service")`, and its log confirms load-balanced resolution:

```text
For 'product-service' URL not provided. Will try picking an instance via load-balancing.
```

Repeated `PUT /produits/1/stock/{stockId}` calls on Inventory triggered `ProductClient.getProduct(1)` through OpenFeign. Product access logs show product lookups split evenly:

| Instance | `GET /produits/1` requests |
|---|---:|
| 8082 | 5 |
| 8092 | 5 |

Evidence: `load-balancing-evidence/feign-distribution-requests.txt`, `feign-loadbalancer-log.txt`, `access-log-product-8082.txt`, and `access-log-product-8092-restarted.txt`.

Note: the configured Resilience4j rate limiter (5 requests/second for `productService`) rejected four calls in the first Feign burst after six successful calls; all requests succeeded after a short pause. This is expected resilience behavior, not a load-balancer failure.

### 5.5 Failure scenario

1. Product Service 8092 process was stopped with `Stop-Process`.
2. Eureka initially retained the stale lease (self-preservation behavior). The stale lease was cancelled through Eureka REST: `DELETE /eureka/apps/PRODUCT-SERVICE/product-service:8092`.
3. Gateway was restarted to refresh its load-balancer cache.
4. Ten requests were sent through the Gateway. All returned HTTP 200 (`failover-requests.txt`).
5. Product 8092 access log received no new requests; every new request appears in the 8082 access log with local port `8082`.

Example post-failover lines:

```text
192.168.56.1 ... "GET /produits HTTP/1.1" 200 123 ... 8082
192.168.56.1 ... "GET /produits HTTP/1.1" 200 123 ... 8082
...
```

Result: stopping one instance did not permanently break requests. The remaining healthy instance served all subsequent traffic.

Product 8092 was restarted afterward for the OpenFeign distribution test, so the final registry again contains both instances.

## 6. Request flow

```text
Client
  |
  v
API Gateway :8080
  |  route product-service -> lb://PRODUCT-SERVICE
  |  Spring Cloud LoadBalancer (round-robin)
  +--> Product Service :8082
  +--> Product Service :8092

Inventory Service :8083
  |  @FeignClient(name = "product-service")
  |  Spring Cloud LoadBalancer (round-robin)
  +--> Product Service :8082
  +--> Product Service :8092

Both Product instances register as PRODUCT-SERVICE in Eureka :8761
and use the same MySQL product_db.
```

## 7. Conclusion

- Two independent Product Service processes ran with the same Eureka name and different ports.
- Eureka reported both as `UP`.
- Gateway and OpenFeign requests were distributed across both instances.
- After one instance was stopped and its stale registry lease/cache was cleared, all requests continued through the surviving instance with HTTP 200.
- No Ribbon usage was introduced, and no unrelated microservice was modified.
