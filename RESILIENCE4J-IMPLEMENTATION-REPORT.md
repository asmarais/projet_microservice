# Resilience4j Implementation Report

## 1. Scope

Resilience4j is applied to the existing outbound OpenFeign calls only:

| Caller | Feign client | Target service | Resilience instance |
|---|---|---|---|
| Inventory Service | `ProductClient` (`product-service`) | Product Service | `productService` |
| Procurement Service | `ProductClient` (`product-service`) | Product Service | `productService` |
| Procurement Service | `SupplierClient` (`supplier-service`) | Supplier Service | `supplierService` |
| Procurement Service | `OperatorClient` (`user-service`) | User Service | `userService` |
| Payment Service | `InvoiceClient` (`procurement-service`) | Procurement Service | `procurementService` |

Product Service is the called dependency in these flows. It has no outbound Feign client and no OpenFeign starter, so no resilience code was added there. No new synchronous Product → Inventory call was introduced. `config-repo/product-service.yml` was not changed.

## 2. Architecture

Each caller uses a shared `RemoteCallExecutor` component. The executor resolves the named Resilience4j instances from the registries and decorates the Feign supplier in this order:

```text
CircuitBreaker( Retry( RateLimiter( Feign call ) ) )
```

An added overload accepts an explicit fallback:

```java
<T> T execute(String dependency,
              Supplier<T> remoteCall,
              Function<Throwable, T> fallback)
```

The fallback is called once, after the retry/rate-limiter/circuit-breaker policy chain reaches a terminal result. It does not run for successful responses.

## 3. Configuration

All configured dependency instances use the same `remoteService` base profile:

| Policy | Setting | Value |
|---|---|---|
| Retry | `maxAttempts` | 3 total attempts |
| Retry | `waitDuration` | 500 ms |
| Retry | `retryExceptions` | `FeignException.FeignServerException`, `RetryableException` |
| Retry | `ignoreExceptions` | `FeignException.FeignClientException` |
| Rate limiter | `limitForPeriod` | 5 requests |
| Rate limiter | `limitRefreshPeriod` | 1 s |
| Rate limiter | `timeoutDuration` | 100 ms |
| Circuit breaker | `slidingWindowType` | `COUNT_BASED` |
| Circuit breaker | `slidingWindowSize` | 10 calls |
| Circuit breaker | `minimumNumberOfCalls` | 5 |
| Circuit breaker | `failureRateThreshold` | 50% |
| Circuit breaker | `waitDurationInOpenState` | 5 s |
| Circuit breaker | `permittedNumberOfCallsInHalfOpenState` | 2 |
| Circuit breaker | `automaticTransitionFromOpenToHalfOpenEnabled` | false |
| Circuit breaker | `recordExceptions` | `FeignException.FeignServerException`, `RetryableException` |
| Circuit breaker | `ignoreExceptions` | `FeignException.FeignClientException`, `RequestNotPermitted` |

OpenFeign connect/read timeouts remain 2 s / 3 s per dependency.

Configuration files:

- `config-repo/inventory-service.yml` — `productService`
- `config-repo/procurement-service.yml` — `productService`, `supplierService`, `userService`
- `config-repo/payment-service.yml` — `procurementService`

## 4. Fallback and error classification

Fallbacks fail closed. They never invent product, stock, supplier, operator, invoice, or settlement data.

| Failure type | Classification | HTTP result | Retried? |
|---|---|---:|---:|
| 404 from a reference lookup | Missing referenced entity | 404 | No |
| Other 4xx from a dependency | Business rejection / invalid reference | 422 | No |
| 5xx from a dependency | Dependency unavailable | 503 | Yes |
| Connection failure / `RetryableException` | Dependency unavailable | 503 | Yes |
| Open circuit (`CallNotPermittedException`) | Dependency unavailable | 503 | No |
| Rate limit (`RequestNotPermitted`) | Dependency unavailable / throttled | 503 | No |
| Unexpected invalid response | Dependency unavailable | 503 | No |

Business-validation failures are converted into dedicated exceptions and mapped by each `@RestControllerAdvice`:

- `ProductReferenceRejectedException` (Inventory)
- `ExternalReferenceRejectedException` + `ExternalReferenceNotFoundException` (Procurement)
- `InvoiceReferenceRejectedException` (Payment)

Failures that mean “downstream cannot serve this request” are mapped to `DependencyUnavailableException` with HTTP 503. Since these failures are terminal after the policy chain, callers receive a meaningful error rather than fabricated data.

Representative service-level fallbacks:

- `StockService.assignProduct` — rejects an invalid Product reference, or reports Product unavailability.
- `InvoiceCommandService` / `InvoiceQueryService` / `ExternalReferenceFallbacks` — reject invalid Supplier/User/Product references, or report the specific dependency as unavailable.
- `SettlementApplicationService` — fail-closed fallbacks for invoice eligibility and totals; missing invoices remain 404 and outages become 503.

## 5. Tests and evidence

### Commands

```powershell
.\mvnw.cmd -B clean verify   # from inventory-service
.\mvnw.cmd -B clean verify   # from procurement-service
.\mvnw.cmd -B clean verify   # from payment-service
```

### Results

| Service | Tests | Failures | Errors | Skipped | Build |
|---|---:|---:|---:|---:|---|
| inventory-service | 19 | 0 | 0 | 0 | SUCCESS |
| procurement-service | 14 | 0 | 0 | 0 | SUCCESS |
| payment-service | 14 | 0 | 0 | 0 | SUCCESS |

### Scenario coverage

`RemoteCallExecutorTest` exists in each caller and covers:

1. **Successful call** — supplier result is returned unchanged.
2. **Three failed attempts at 500 ms intervals** — a 503 Feign exception is retried 3 times; adjacent attempt timestamps are asserted between 450 ms and 1500 ms (tolerance for scheduler jitter).
3. **Rate limit exceeded** — five calls succeed in a one-second period; the sixth throws `RequestNotPermitted`.
4. **No retry for business errors** — a 400 Feign exception produces exactly 1 attempt.
5. **Fallback execution** — fallback runs exactly once after 3 failed attempts and receives the terminal failure.
6. **Circuit opens, blocks calls, then recovers** — after the configured failure threshold the state is `OPEN`, subsequent calls are rejected with `CallNotPermittedException`, and after the open wait a successful half-open call closes the circuit.

Additional tests cover the service-level fallback classification:

- Inventory `StockServiceTest` — Product 404, outage, and no fabricated assignment.
- Procurement `ExternalReferenceFallbacksTest` — 404, 4xx rejection, outage, and policy failure classification.
- Procurement/Payment runtime endpoint tests — HTTP status mapping for resilience failures.

## 6. Operational notes

- The modified Resilience4j YAML profiles are currently uncommitted in the nested `config-repo` Git repository. Config Server reads branch `main`, so those profile changes are not served until committed. The Java tests construct the equivalent configurations programmatically and therefore verify behavior independently of Config Server availability.
- Retry applies only to transient/recoverable downstream failures. 4xx business rejections are excluded from retry and circuit-breaker recording.
- Product Service was intentionally left unchanged for this phase.
