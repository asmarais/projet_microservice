# Monitoring & Metrics Implementation Report

## 1. Objective

Add Prometheus-compatible Micrometer metrics to every microservice and infrastructure component, expose
`/actuator/prometheus`, keep monitoring endpoints off the public service ports, and verify that Prometheus
scrapes all intended targets.

Grafana visualisation is delivered separately in `GRAFANA-MONITORING-REPORT.md`.

## 2. Existing configuration inspected

| Component | Boot version | Actuator before | Micrometer Prometheus before |
|---|---|---|---|
| backend monolith | 4.1.1 | yes | yes (excluded from microservice scrape jobs) |
| config-server | 4.0.9 | no | no |
| discovery-server (Eureka) | 4.0.9 | no | no |
| api-gateway | 4.0.9 | no | no |
| product-service | 4.0.9 | yes | no |
| inventory-service | 4.0.9 | yes | no |
| supplier-service | 4.0.9 | yes | no |
| user-service | 4.0.9 | yes | no |
| procurement-service | 4.0.9 | yes | no |
| payment-service | 4.0.9 | yes | no |

Spring Cloud `2025.1.4`, Resilience4j `2.4.0`, Java 21. Config Server serves `config-repo/*.yml` from a local
Git repository (`file:../../config-repo`, label `main`).

## 3. Dependencies added

All versions are managed by the Spring Boot parent unless stated otherwise.

| Service | Dependencies added |
|---|---|
| config-server | `spring-boot-starter-actuator`, `io.micrometer:micrometer-registry-prometheus` (runtime) |
| discovery-server | `spring-boot-starter-actuator`, `io.micrometer:micrometer-registry-prometheus` (runtime) |
| api-gateway | `spring-boot-starter-actuator`, `io.micrometer:micrometer-registry-prometheus` (runtime) |
| product-service | `io.micrometer:micrometer-registry-prometheus` (runtime) |
| supplier-service | `io.micrometer:micrometer-registry-prometheus` (runtime) |
| user-service | `io.micrometer:micrometer-registry-prometheus` (runtime) |
| inventory-service | `io.micrometer:micrometer-registry-prometheus`, `io.github.resilience4j:resilience4j-micrometer:2.4.0` |
| procurement-service | `io.micrometer:micrometer-registry-prometheus`, `io.github.resilience4j:resilience4j-micrometer:2.4.0` |
| payment-service | `io.micrometer:micrometer-registry-prometheus`, `io.github.resilience4j:resilience4j-micrometer:2.4.0` |

`resilience4j-micrometer` supplies the `MeterBinder` implementations that publish retry, circuit breaker
and rate limiter metrics into Micrometer. The already-configured Resilience4j instances are
`productService` (Inventory), `productService`/`supplierService`/`userService` (Procurement) and
`procurementService` (Payment).

## 4. Actuator configuration

Configured in `config-repo/*.yml` (effective Config Server properties) and mirrored in each service's
local `application.properties` (fallback). Config Server, which cannot configure itself, only uses its
local file.

```yaml
management:
  endpoints:
    web:
      exposure:
        include: health,info,metrics,prometheus
      base-path: /actuator
  endpoint:
    health:
      probes:
        enabled: true
      show-details: never
  server:
    port: <SERVICE>_MANAGEMENT_PORT
    address: 127.0.0.1
  metrics:
    tags:
      application: ${spring.application.name}
    distribution:
      percentiles-histogram:
        http.server.requests: true
      slo:
        http.server.requests: 100ms,250ms,500ms,1s
```

Property names were confirmed against the Spring Boot 4.0.9 configuration metadata
(`spring-boot-micrometer-metrics` / `spring-boot-micrometer-observation` jars):
the observation name is `http.server.requests` and `management.metrics.distribution.*` is still valid.

### Security posture

* Actuator is bound to **dedicated management ports on `127.0.0.1` only**; the public service ports
  (8080-8087, 8761, 8888, 8092) do not expose actuator endpoints.
* Only `health`, `info`, `metrics` and `prometheus` are exposed. Sensitive endpoints such as `env`,
  `configprops`, `heapdump`, `threaddump` and `shutdown` are not exposed.
* `show-details: never` prevents health details leaking.
* No Spring Security dependency was added: these are local host processes and loopback binding is the
  appropriate control for this architecture. In a container deployment, restrict the management port
  with a network policy or a service mesh rule instead.

### Management ports

| Service | Application port | Management port |
|---|---:|---:|
| api-gateway | 8080 | 9080 |
| discovery-server | 8761 | 9081 |
| product-service (instance 1) | 8082 | 9082 |
| product-service (instance 2) | 8092 | 9092 (override `--management.server.port=9092`) |
| inventory-service | 8083 | 9083 |
| supplier-service | 8084 | 9084 |
| user-service | 8085 | 9085 |
| procurement-service | 8086 | 9086 |
| payment-service | 8087 | 9087 |
| config-server | 8888 | 9088 |

## 5. Prometheus configuration

`monitoring/prometheus/prometheus.yml` (local process) and `monitoring/prometheus/prometheus.docker.yml`
(Docker Compose, uses `host.docker.internal`) define a 15s scrape interval and one job per service with
`metrics_path: /actuator/prometheus`. Product Service has two static targets in the same job.

Validated with:

```
promtool check config monitoring/prometheus/prometheus.yml
SUCCESS: ... is valid prometheus config file syntax
```

## 6. Scrape targets - actual results

`GET http://127.0.0.1:9090/api/v1/targets?state=active` returned **11 targets, 11 UP, 0 DOWN**:

| Job | Instance | Health |
|---|---|---|
| api-gateway | 127.0.0.1:9080 | up |
| config-server | 127.0.0.1:9088 | up |
| eureka-server | 127.0.0.1:9081 | up |
| inventory-service | 127.0.0.1:9083 | up |
| payment-service | 127.0.0.1:9087 | up |
| procurement-service | 127.0.0.1:9086 | up |
| product-service | 127.0.0.1:9082 | up |
| product-service | 127.0.0.1:9092 | up |
| prometheus | 127.0.0.1:9090 | up |
| supplier-service | 127.0.0.1:9084 | up |
| user-service | 127.0.0.1:9085 | up |

Evidence: `monitoring/prometheus/evidence/targets.txt`.

## 7. Metric families - actual results

The Prometheus name index (`/api/v1/label/__name__/values`) contains 433 metric names. Relevant families:

| Requirement | Metric | Found |
|---|---|---|
| HTTP requests | `http_server_requests_seconds_count/_sum/_bucket/_max` | yes |
| JVM memory | `jvm_memory_used_bytes`, `jvm_memory_max_bytes` | yes |
| JVM CPU | `process_cpu_usage`, `system_cpu_usage` | yes |
| Database connections | 15 `hikaricp_connections_*` series | yes (6 datasource services) |
| Resilience4j | 12 `resilience4j_*` series | yes (Inventory, Procurement, Payment) |
| Uptime / health | `process_uptime_seconds`, `up` | yes |

Actual Resilience4j metric names emitted by version 2.4.0 (important for queries):

```
resilience4j_retry_calls_total{application,kind,name}
resilience4j_circuitbreaker_calls_seconds_count{application,kind,name}
resilience4j_circuitbreaker_state{application,name,state}   # 0/1 per state label
resilience4j_circuitbreaker_not_permitted_calls_total{application,kind,name}
resilience4j_circuitbreaker_failure_rate{application,name}
resilience4j_ratelimiter_available_permissions{application,name}
resilience4j_ratelimiter_waiting_threads{application,name}
```

Evidence: `monitoring/prometheus/evidence/metric-families.txt`.

## 8. Example queries

```promql
# Request rate per service
sum by (job) (rate(http_server_requests_seconds_count[1m]))

# Status code distribution
sum by (status) (rate(http_server_requests_seconds_count[1m]))

# 5xx error percentage
100 * sum by (job) (rate(http_server_requests_seconds_count{status=~"5.."}[1m]))
  / clamp_min(sum by (job) (rate(http_server_requests_seconds_count[1m])), 0.0001)

# Average and p95 response time
sum by (job) (rate(http_server_requests_seconds_sum[1m]))
  / clamp_min(sum by (job) (rate(http_server_requests_seconds_count[1m])), 0.0001)
histogram_quantile(0.95, sum by (le, job) (rate(http_server_requests_seconds_bucket[1m])))

# JVM heap used (MiB)
sum by (job, instance) (jvm_memory_used_bytes{area="heap"}) / 1024 / 1024

# CPU usage
process_cpu_usage

# HikariCP connections
sum by (job) (hikaricp_connections_active)
sum by (job) (hikaricp_connections_idle)

# Resilience4j
sum by (job, kind) (rate(resilience4j_retry_calls_total[1m]))
resilience4j_circuitbreaker_state
resilience4j_ratelimiter_available_permissions
sum by (job) (rate(resilience4j_circuitbreaker_calls_seconds_count{kind="failed"}[1m]))
```

## 9. Verification summary

* `mvn -B -DskipTests package` succeeded for all nine modules.
* Rebuilt jars restarted successfully; Config Server returned `{"status":"UP"}` on port 9088 and
  served `management.endpoints.web.exposure.include=health,info,metrics,prometheus` to clients.
* All eleven Prometheus targets are UP.
* Direct calls to each `/actuator/prometheus` endpoint returned HTTP 200 with the expected metric
  families.
* 64 HTTP requests were sent through the API Gateway across eight route families; all returned 200.
  Post-traffic PromQL confirmed non-zero `http_server_requests_seconds_count` counters on Product
  (8 per instance), Inventory (8), Supplier (16), Procurement (8), Payment (8), User and Gateway.
  Evidence: `monitoring/grafana/evidence/traffic-summary.txt`,
  `http-request-rate-after-traffic.txt`, `http-status-codes.txt`.
* All dashboard PromQL expressions were executed against the Prometheus HTTP API and returned
  `status=success`; evidence in `monitoring/prometheus/evidence/dashboard-query-checks.txt`.

## 10. Files changed

* POMs: `infrastructure/{config-server,discovery-server,api-gateway}/pom.xml`,
  `product-service/pom.xml`, `inventory-service/pom.xml`, `supplier-service/pom.xml`,
  `user-service/pom.xml`, `procurement-service/pom.xml`, `payment-service/pom.xml`.
* Configuration: `config-repo/*.yml`, all service `src/main/resources/application.properties`.
* Prometheus: `monitoring/prometheus/prometheus.yml`, `monitoring/prometheus/prometheus.docker.yml`.
* Evidence: `monitoring/prometheus/evidence/`, `monitoring/grafana/evidence/`.
