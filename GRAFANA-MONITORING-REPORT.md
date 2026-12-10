# Grafana Monitoring Report

## 1. Objective

Add Grafana on top of the existing Prometheus instance, provision the data source and dashboards from
configuration files, keep credentials out of source control, and verify that panels update with real
application traffic and react to a service failure.

## 2. Infrastructure added

### Files

| File | Purpose |
|---|---|
| `monitoring/docker-compose.yml` | Reproducible monitoring stack (Prometheus `v3.16.0` + Grafana `13.3.1`), named volumes for persistence |
| `monitoring/.env.example` | Template for `GRAFANA_ADMIN_USER` / `GRAFANA_ADMIN_PASSWORD` (no real values) |
| `monitoring/grafana/provisioning/datasources/prometheus.yml` | Declarative Prometheus data source (`uid: prometheus`) |
| `monitoring/grafana/provisioning/dashboards/dashboards.yml` | Declarative file-based dashboard provider (`Achat Platform` folder) |
| `monitoring/grafana/dashboards/system-overview.json` | System overview dashboard |
| `monitoring/grafana/dashboards/performance.json` | Performance dashboard |
| `monitoring/grafana/dashboards/resilience.json` | Resilience dashboard |
| `monitoring/grafana/dashboards/infrastructure.json` | Infrastructure dashboard |

### Containers, storage and credentials

```yaml
services:
  grafana:
    image: grafana/grafana:13.3.1
    environment:
      GF_SECURITY_ADMIN_USER: ${GRAFANA_ADMIN_USER:?Set GRAFANA_ADMIN_USER in monitoring/.env}
      GF_SECURITY_ADMIN_PASSWORD: ${GRAFANA_ADMIN_PASSWORD:?Set GRAFANA_ADMIN_PASSWORD in monitoring/.env}
      GF_USERS_ALLOW_SIGN_UP: "false"
      GF_AUTH_ANONYMOUS_ENABLED: "false"
    volumes:
      - grafana-data:/var/lib/grafana                       # persistent data
      - ./grafana/provisioning:/etc/grafana/provisioning:ro
      - ./grafana/dashboards:/var/lib/grafana/dashboards:ro
    ports:
      - "3000:3000"
```

* **Persistent storage:** named Docker volume `grafana-data` mounted at `/var/lib/grafana`
  (dashboards, users, sessions, alert rules). Prometheus data uses `prometheus-data`.
* **Credentials:** supplied only through `monitoring/.env` (git-ignored) and required by the compose
  `${VAR:?...}` interpolation, so startup fails if they are absent. No default administrator password
  is present in any committed file. `.env.example` ships with empty values.
* **Reproducibility:** data source and all four dashboards are provisioned from files; no manual UI
  setup is required. `docker compose -f monitoring/docker-compose.yml config` renders successfully.

### Data source

`monitoring/grafana/provisioning/datasources/prometheus.yml`:

```yaml
apiVersion: 1
datasources:
  - name: Prometheus
    uid: prometheus
    type: prometheus
    access: proxy
    url: ${PROMETHEUS_URL}
    isDefault: true
    editable: false
    jsonData:
      timeInterval: 15s
      httpMethod: POST
```

`PROMETHEUS_URL` is `http://prometheus:9090` in Docker and `http://127.0.0.1:9090` for a local
Grafana process, so the same provisioning file works in both modes.

## 3. Dashboards and panels

All four dashboards use the provisioned `Prometheus` datasource, a 10s auto-refresh, a 15-minute
default window, and a `job` template variable populated with `label_values(up, job)` (the Resilience
dashboard uses `resilience4j_retry_calls_total` as the source). `job=~"$job"` supports multi-select
and All.

### 3.1 System Overview (`achat-system-overview`)

| Panel | Type | Query | Description |
|---|---|---|---|
| Service Availability | Stat | `up{job=~"$job"}` | One stat per target: green UP / red DOWN |
| Request Rate | Timeseries | `sum by (job) (rate(http_server_requests_seconds_count{job=~"$job"}[1m]))` | Requests/sec per service |
| HTTP Response Status Codes | Timeseries | `sum by (status) (rate(http_server_requests_seconds_count{job=~"$job"}[1m]))` | Traffic split by status code |
| Error Rate (5xx %) | Timeseries | `100 * sum by (job) (rate(http_server_requests_seconds_count{job=~"$job",status=~"5.."}[1m])) / clamp_min(sum by (job) (rate(http_server_requests_seconds_count{job=~"$job"}[1m])), 0.0001)` | Server-error percentage with 1%/5% thresholds |

### 3.2 Performance (`achat-performance`)

| Panel | Type | Query | Description |
|---|---|---|---|
| Average Response Time | Timeseries | `sum by (job) (rate(http_server_requests_seconds_sum{job=~"$job"}[1m])) / clamp_min(sum by (job) (rate(http_server_requests_seconds_count{job=~"$job"}[1m])), 0.0001)` | Mean HTTP duration |
| 95th Percentile Response Time | Timeseries | `histogram_quantile(0.95, sum by (le, job) (rate(http_server_requests_seconds_bucket{job=~"$job"}[1m])))` | p95 from the Micrometer histogram enabled in Actuator config |
| JVM Heap Memory Used (MiB) | Timeseries | `sum by (job, instance) (jvm_memory_used_bytes{job=~"$job",area="heap"}) / 1024 / 1024` | Heap usage per instance |
| CPU Usage | Timeseries | `process_cpu_usage{job=~"$job"}` | Process CPU utilisation |

### 3.3 Resilience (`achat-resilience`)

| Panel | Type | Query | Description |
|---|---|---|---|
| Retry Activity | Timeseries | `sum by (job, kind) (rate(resilience4j_retry_calls_total{job=~"$job"}[1m]))` | Retry outcomes by `kind` |
| Circuit Breaker State | Timeseries | `resilience4j_circuitbreaker_state{job=~"$job"}` | 1 = active state (`closed`, `half_open`, `open`, …) |
| Rate Limiter Activity | Timeseries | `resilience4j_ratelimiter_available_permissions{job=~"$job"}`, `resilience4j_ratelimiter_waiting_threads{job=~"$job"}`, `sum by (job, name) (rate(resilience4j_circuitbreaker_not_permitted_calls_total{job=~"$job"}[1m]))` | Permits, queued threads and rejected calls |
| Failed Remote Calls | Timeseries | `sum by (job, name) (rate(resilience4j_circuitbreaker_calls_seconds_count{job=~"$job",kind="failed"}[1m]))`, `sum by (job, name) (rate(resilience4j_retry_calls_total{job=~"$job",kind=~"failed.*"}[1m]))` | CB and retry failures |

Metric names were corrected after inspecting the live `/actuator/prometheus` output of Resilience4j
2.4.0: circuit breaker call counters are `..._calls_seconds_count` (not `_total`), the state gauge has
a `state` label, and the rate limiter exposes `available_permissions` / `waiting_threads` gauges.

### 3.4 Infrastructure (`achat-infrastructure`)

| Panel | Type | Query | Description |
|---|---|---|---|
| Instance Availability | Table (instant) | `up{job=~"$job"}` | One row per target with UP/DOWN colour mapping |
| Service Uptime (hours) | Timeseries | `process_uptime_seconds{job=~"$job"} / 3600` | Resets show restarts |
| Database Connections | Timeseries | `sum by (job) (hikaricp_connections_active{job=~"$job"})`, `..._idle`, `..._max` | HikariCP pool usage |
| Healthy Targets | Stat | `sum(up)`, `count(up)` | Current UP count out of total |

## 4. Verification

Grafana `13.3.1` (commit `da3aa3ff57`) was started locally with the credentials supplied only via
environment variables (`GF_SECURITY_ADMIN_USER`, `GF_SECURITY_ADMIN_PASSWORD` — the local values
used for verification are **not** stored in any committed file). Verification was done through the
Grafana HTTP API and the rendered dashboards in the browser.

> **Configuration fix made during verification.** The dashboard provider originally used
> `path: ${GRAFANA_DASHBOARDS_PATH:/var/lib/grafana/dashboards}`. Grafana provisioning supports only
> `$VAR` / `${VAR}` (no `:default` fallback), so it resolved to an empty path and provisioned 82
> bundled sample dashboards instead of our four. It was changed to `path: ${GRAFANA_DASHBOARDS_PATH}`
> and `GRAFANA_DASHBOARDS_PATH: /var/lib/grafana/dashboards` was added to the Grafana service in
> `monitoring/docker-compose.yml`. After the fix the API returns exactly the four intended
> dashboards and no provisioning errors are logged.

### 4.1 Prometheus data source

`GET /api/health` → `{"database":"ok","version":"13.3.1",...}`.

`GET /api/datasources` → one data source:

| id | uid | name | type | default | url |
|---|---|---|---|---|---|
| 1 | `prometheus` | Prometheus | prometheus | ✅ | `http://127.0.0.1:9090` |

`GET /api/search?query=Achat&type=dash-db` → the four provisioned dashboards:

| uid | title | folder |
|---|---|---|
| `achat-system-overview` | Achat Platform - System Overview | Achat Platform |
| `achat-performance` | Achat Platform - Performance | Achat Platform |
| `achat-resilience` | Achat Platform - Resilience | Achat Platform |
| `achat-infrastructure` | Achat Platform - Infrastructure | Achat Platform |

A proxied query through the data source
(`GET /api/datasources/proxy/uid/prometheus/api/v1/query?query=up`) returned **11 series**, all
with value `1`:

```
api-gateway:9080, prometheus:9090, eureka-server:9081, product-service:9082,
product-service:9092, procurement-service:9086, user-service:9085,
supplier-service:9084, inventory-service:9083, payment-service:9087, config-server:9088
```

This proves the data source is reachable from Grafana and all scrape targets are UP. ✅

### 4.2 Traffic generation

A burst of **48 successful GET requests** (8 iterations × 6 gateway routes:
`/api/produits`, `/api/fournisseurs`, `/api/operateurs`, `/api/stocks`,
`/api/facture/retrieve-all-factures`, `/api/reglements`) was sent through the gateway. Raw output:
`monitoring/grafana/evidence/grafana-traffic.txt`.

Panel queries re-run through the Grafana proxy after the traffic returned live data:

| Dashboard panel | Query (simplified) | Result |
|---|---|---|
| Service Availability | `up` | 11 series, all `1` ✅ |
| Request Rate | `sum by (job) (rate(http_server_requests_seconds_count[1m]))` | 9 job series ✅ |
| HTTP Status Codes | `sum by (status) (rate(http_server_requests_seconds_count[1m]))` | statuses `200`, `201`, `204`, `404`, `UNKNOWN` ✅ |
| Average Response Time / p95 | `..._seconds_sum` and `..._seconds_bucket` | 9 series / 657 `le` buckets ✅ |
| JVM Heap / CPU | `jvm_memory_used_bytes{area="heap"}`, `process_cpu_usage` | 9 / 10 series ✅ |
| Retry / Circuit Breaker / Rate Limiter | `resilience4j_*` | 20 / 30 / 5 series ✅ |
| Uptime / DB connections | `process_uptime_seconds`, `hikaricp_connections_active` | 10 / 7 series ✅ |

All four dashboards rendered their panels with non-empty graphs in the browser. ✅

### 4.3 Failure test

Five failing requests were sent (`POST /api/facture/add-facture` with nonexistent product
`99999`, supplier `1`). Each returned **404**, exercising the fail-closed fallback and the
Resilience4j retry/circuit-breaker path in `procurement-service`. The failure is visible in the
HTTP status panel and in Prometheus:

```
sum by (job, status) (increase(http_server_requests_seconds_count{status=~"4..|5.."}[10m])):
  job=product-service     status=404 count≈5.3
  job=procurement-service status=404 count≈5.3
  job=api-gateway         status=404 count≈5.4
```

The 5xx error-rate panel correctly remained at 0 (the injected failures were 4xx client errors),
while the status-code panel showed the 404 spike. ✅

### 4.4 Screenshots

Full-page screenshots of all four rendered dashboards are stored under
`monitoring/grafana/evidence/screenshots/`:

- `01-system-overview.png` — availability stats, request rate, status codes, error rate
- `02-performance.png` — average/p95 response time, JVM heap, CPU
- `03-resilience.png` — retry, circuit breaker, rate limiter panels
- `04-infrastructure.png` — instance table, uptime, DB connections, healthy-target stat

Each screenshot was captured after confirming the dashboard canvas panels had rendered (the
Grafana UI was logged in with the env-only credentials; no password appears in the images or in
source control). ✅
