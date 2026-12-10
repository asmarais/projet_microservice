# Zipkin Distributed Tracing — Implementation & Verification Report

**Project:** `projet_microservice` (Spring Boot 4.0.9 / Spring Cloud 2025.1.4 / Java 21)
**Status:** ✅ Implemented and verified end-to-end
**Date:** 2026-11-18
**Tracer:** Micrometer Tracing + Brave (exported to Zipkin) — **not** Spring Cloud Sleuth (removed as of Boot 3 / Cloud 2022)

---

## 1. Objective

Provide distributed tracing across the API Gateway and every business service so that a single
request can be followed as one trace containing multiple spans across several services, including
outbound OpenFeign calls. Traces must be visible in Zipkin with correct parent/child relationships,
HTTP status, error flags and latency, and must be correlatable with application logs via trace/span IDs.

---

## 2. What was implemented

### 2.1 Dependencies (all 9 services)

Every microservice and infrastructure app declares the Micrometer→Zipkin bridge:

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-zipkin</artifactId>
</dependency>
```

Applied to: `config-server`, `discovery-server`, `api-gateway`, `product-service`,
`inventory-service`, `supplier-service`, `user-service`, `procurement-service`, `payment-service`
(the legacy `backend` monolith is intentionally excluded from the microservice tracing fabric).

`spring-boot-starter-zipkin` pulls in `micrometer-tracing-bridge-brave` and
`zipkin-reporter-brave`. Spring Boot auto-configures the `Tracer`, `Propagator` and
`ZipkinSpanHandler` — no custom tracing beans are required.

### 2.2 The missing piece: `feign-micrometer`

**Root cause found during verification:** gateway→service traces worked (3 spans), but outbound
OpenFeign calls produced **no CLIENT spans** and did **not** propagate the trace context to the
downstream service. In Spring Cloud OpenFeign 5.0.x, Micrometer instrumentation is provided by an
**optional** dependency (`io.github.openfeign:feign-micrometer`) which is not on the classpath by
default even though `spring.cloud.openfeign.micrometer.enabled` defaults to `true`.

Fix — added to the three Feign-using services (`procurement-service`, `payment-service`,
`inventory-service`):

```xml
<!-- Instruments OpenFeign calls with Micrometer observations so trace context
     is propagated to downstream services (Brave/W3C) and CLIENT spans are emitted. -->
<dependency>
    <groupId>io.github.openfeign</groupId>
    <artifactId>feign-micrometer</artifactId>
</dependency>
```

The version (`13.6.1`) is BOM-managed by Spring Cloud — no explicit version is declared. After the
fix the packaged jars contain `BOOT-INF/lib/feign-micrometer-13.6.1.jar` and multi-service traces
appear in Zipkin (see §4).

### 2.3 Centralized configuration (Config Server)

Tracing is configured once per service in `config-repo/*.yml` (all 8 microservice/infra config
files carry the block), with matching local defaults in each `application.properties`:

```yaml
management:
  tracing:
    enabled: true
    sampling:
      probability: ${TRACING_SAMPLING_PROBABILITY:1.0}   # 100% sampling for demo
    propagation:
      produce: W3C,B3          # emit both W3C traceparent and B3 single/multi headers
      consume: W3C,B3,B3_MULTI # accept incoming headers in any supported format
    export:
      enabled: true
      zipkin:
        endpoint: ${ZIPKIN_ENDPOINT:http://localhost:9411/api/v2/spans}
logging:
  pattern:
    level: "%5p [${spring.application.name:},%X{traceId:-},%X{spanId:-}]"
```

**Propagation formats.** `W3C` emits the standard `traceparent`/`tracestate` headers; `B3`
emits `X-B3-TraceId`, `X-B3-SpanId`, `X-B3-Sampled`. Advertising both makes the fabric
interoperable with either convention. `consume` also accepts `B3_MULTI` for upstreams that send
the multi-header B3 variant. This is what lets the gateway's span context survive the Feign hop
into product/supplier/user services (Brave reads the injected headers and creates a child span
under the same trace).

**Sampling.** 1.0 in this demo so every request is traced; override with the
`TRACING_SAMPLING_PROBABILITY` environment variable in production.

**Log correlation.** The `traceId` and `spanId` MDC values are printed on every log line, so a
log entry can be matched to its Zipkin trace.

### 2.4 Zipkin server

Zipkin runs as a container in `monitoring/docker-compose.yml`:

```yaml
zipkin:
  image: openzipkin/zipkin:3.5.1
  container_name: achat-zipkin
  environment:
    STORAGE_TYPE: mem
  ports:
    - "9411:9411"
```

For local (non-Docker) verification the standalone executable is available at
`monitoring/zipkin/zipkin-server-3.5.1-exec.jar`. UI/API: `http://localhost:9411`.
For local runs the env var `ZIPKIN_ENDPOINT` points at
`http://localhost:9411/api/v2/spans`; in Docker Compose it resolves through service DNS.

---

## 3. Verification procedure

1. Start MySQL, Zipkin, Config Server (8888/9088), Eureka (8761/9081), Gateway (8080/9080),
   both Product instances (8082/8092), Inventory, Supplier, User, Procurement, Payment,
   Prometheus and Grafana. All 13 monitored endpoints reported **READY**.
2. Confirm Eureka registration: `API-GATEWAY`, `INVENTORY-SERVICE`, `PAYMENT-SERVICE`,
   `PROCUREMENT-SERVICE`, `PRODUCT-SERVICE` (**2 instances**), `SUPPLIER-SERVICE`, `USER-SERVICE`.
3. Seed minimal data through the gateway: supplier id 1, operator id 1, product id 1 (price 10),
   stock 1.
4. Generate traffic through `localhost:8080` (gateway) so the full chain is exercised:
   - `POST /api/facture/add-facture` (Gateway → Procurement → Supplier + Product Feign calls)
   - `PUT /api/facture/assignOperateurToFacture/1/{id}` (→ User Feign)
   - `POST /api/reglements` (Gateway → Payment → Procurement Feign eligibility check)
   - `PUT /api/produits/1/stock/1` (Gateway → Inventory → Product Feign)
   - a deliberately failing `POST /api/facture/add-facture` with product `99999` (404, error span)
5. Query the Zipkin API: `/api/v2/services`, `/api/v2/traces?limit=200`, `/api/v2/trace/{id}`.

Raw command output is saved in `monitoring/zipkin/evidence/`:
`generated-traffic.txt`, `generated-traffic-feign.txt`, `invoice-id.txt`, `zipkin-services.txt`,
`zipkin-traces-summary.json`, `zipkin-multiservice-traces.txt`, `zipkin-successful-trace.txt`.

---

## 4. Verification results

### 4.1 Services reporting spans to Zipkin

```
api-gateway, config-server, discovery-server, inventory-service, payment-service,
procurement-service, product-service, supplier-service, user-service
```
All 9 services appear in `/api/v2/services`. ✅

### 4.2 One trace, multiple spans, multiple services ✅

The `feign-micrometer` fix raised the number of multi-service (>3 span) traces from **0 to 5**
in the 200 most recent traces. Representative traces:

#### Successful invoice creation — 7 spans / 4 services
Trace ID `6afd60a9a4ddc9307c752b5f7d2d8ac6`:

```
[http post                        ] svc=api-gateway          kind=SERVER parent=False dur=466.85ms status=200
[http post                        ] svc=api-gateway          kind=CLIENT parent=True  dur=459.05ms
[http post /facture/add-facture   ] svc=procurement-service  kind=SERVER parent=True  dur=446.90ms status=200
[http get                         ] svc=procurement-service  kind=CLIENT parent=True  dur=127.56ms  SupplierClient
[http get /internal/v1/suppliers… ] svc=supplier-service     kind=SERVER parent=True  dur=9.87ms   status=200
[http get                         ] svc=procurement-service  kind=CLIENT parent=True  dur=56.10ms   ProductClient
[http get /produits/{productId}   ] svc=product-service      kind=SERVER parent=True  dur=30.76ms  status=200
```

This single trace contains the gateway SERVER+CLIENT pair, the business-service SERVER span,
and both Feign CLIENT spans with their downstream SERVER spans — proving context propagation
across four services in one trace.

#### Payment creation — 5 spans / 3 services
Trace ID `6afd60aa19ba89e6d500e94beeed1d69`:

```
[http post /reglements            ] svc=payment-service      kind=SERVER dur=353.45ms status=201
[http get  (InvoiceClient)        ] svc=payment-service      kind=CLIENT dur=137.46ms
[http get /internal/v1/invoices/… ] svc=procurement-service  kind=SERVER dur=13.12ms status=200
```

#### Operator assignment — 5 spans / 3 services
Trace ID `6afd60aa75f1ff0bc74dea6751d4269f` (Gateway → Procurement → User Feign).

#### Failed downstream call — 7 spans / 4 services, error visible
Trace ID `6afd60ab485901a5ed3d2bd0f6406cfe`:

```
[http post /facture/add-facture   ] svc=procurement-service  kind=SERVER dur=54.66ms  status=404
[http get  (ProductClient)        ] svc=procurement-service  kind=CLIENT dur=23.36ms
[http get /produits/{productId}   ] svc=product-service      kind=SERVER dur=20.79ms  status=404
```
The 404 from the nonexistent product is recorded on the downstream SERVER span and the root
gateway span (`outcome=CLIENT_ERROR`), so failures and their latency are traceable. ✅

### 4.3 Feign CLIENT spans present

`/api/v2/traces?limit=200` returned **7 Feign CLIENT spans** from business services, e.g.:

```
procurement-service: SupplierClient  http.url=/internal/v1/suppliers/{supplierId}  status=200
procurement-service: ProductClient   http.url=/produits/{productId}               status=404
procurement-service: OperatorClient  http.url=/internal/v1/operators/{operatorId} status=200
payment-service:     InvoiceClient   http.url=/internal/v1/invoices/{invoiceId}/payment-eligibility status=200
inventory-service:   ProductClient   http.url=/{productId}                        status=200
```
Before the fix this count was **0**. ✅

### 4.4 Latency data

Every span carries a `duration` in microseconds (converted to ms above). Slow downstream calls
(e.g. the 127.56 ms SupplierClient call) are visible in the trace waterfall, satisfying the
latency-visualization requirement. ✅

---

## 5. Screenshots

Zipkin UI screenshots are stored under `monitoring/zipkin/evidence/screenshots/`:

- `01-trace-waterfall.png` — the 7-span, 4-service successful invoice trace
  `6afd60a9a4ddc9307c752b5f7d2d8ac6`, showing the root `api-gateway` span (466.849 ms),
  the `procurement-service` SERVER span, and the nested Feign CLIENT→SERVER spans to
  `supplier-service` and `product-service`. The UI reports **Services: 4, Total Spans: 7**.
- `02-search-results.png` — the trace list view populated with live traces from all services.

API-derived raw span trees in `zipkin-multiservice-traces.txt` and `zipkin-successful-trace.txt`
are retained as the reproducible textual evidence complementing the screenshots.

---

## 6. Summary of acceptance criteria

| Criterion | Result |
|---|---|
| Micrometer Tracing (not Sleuth) | ✅ `spring-boot-starter-zipkin` (Brave bridge) |
| Zipkin server running | ✅ `openzipkin/zipkin:3.5.1`, port 9411 |
| All services configured via centralized config | ✅ 8 `config-repo/*.yml` + local defaults |
| Trace/span IDs in logs | ✅ MDC in `logging.pattern.level` |
| W3C + B3 propagation | ✅ `produce: W3C,B3`, `consume: W3C,B3,B3_MULTI` |
| Sampling configurable | ✅ `TRACING_SAMPLING_PROBABILITY` (1.0 demo) |
| Gateway → service spans | ✅ 3-span traces on every routed request |
| OpenFeign spans + propagation | ✅ fixed with `feign-micrometer`; 7 CLIENT spans |
| One trace with multiple spans across services | ✅ up to 7 spans / 4 services |
| Errors, latency, failed calls visible | ✅ 404 error trace + per-span durations |
| Evidence artifacts | ✅ `monitoring/zipkin/evidence/` |
