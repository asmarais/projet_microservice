# Achat Purchasing and Stock Management

This is the complete setup, operation and testing guide for the Achat platform.
It covers an Angular UI, the legacy Spring Boot monolith, six independently
built microservices (Product, Inventory, Supplier, User, Procurement and
Payment), Spring Cloud infrastructure (Config Server, Eureka, API Gateway), a
full Docker Compose deployment, and a Prometheus/Grafana/Zipkin observability
stack. The system manages products, stock, suppliers, supplier invoices,
operators and invoice settlements; it is **not** a customer e-commerce app.

> **Current integration status:** The Angular development proxy sends `/api`
> unchanged to the API Gateway. Gateway routes in `config-repo/api-gateway.yml`
> forward Product, Category, Stock, Supplier, Activity-sector, Operator,
> Invoice and Settlement paths to the corresponding microservices via Eureka;
> unmatched `/api/**` paths fall back to the monolith. Each route strips `/api`
> once. The nested `config-repo` is on branch `main`. The Docker stack runs
> Config Server with the `native` profile and reads the working tree directly.
> **For a manual local run, start Config Server with the same `native` profile
> (section 5.3)** so the current management-port, tracing, metrics and
> documentation-route YAML is served without committing. If you use the default
> Git-backed mode instead, Config Server serves only files committed on `main`,
> and those newer routes/settings will not be visible.

---

## Table of contents

1. [Architecture at a glance](#1-architecture-at-a-glance)
2. [Deliverables and reports](#2-deliverables-and-reports)
3. [Prerequisites and pre-flight checks](#3-prerequisites-and-pre-flight-checks)
4. [Path A — full stack with Docker Compose (recommended)](#4-path-a--full-stack-with-docker-compose-recommended)
5. [Path B — manual local run without Compose](#5-path-b--manual-local-run-without-compose)
6. [Complete API reference](#6-complete-api-reference)
7. [Testing guide](#7-testing-guide)
8. [Troubleshooting](#8-troubleshooting)
9. [Appendix — environment variables, evidence and file map](#9-appendix--environment-variables-evidence-and-file-map)

---

## 1. Architecture at a glance

```text
Browser / Angular UI (:4200)
        |
        | /api/**  (proxy forwards unchanged)
        v
API Gateway (:8080)  ---- routes via lb://SERVICE-ID (Eureka) ----+
        |                                                       |
        +--> PRODUCT-SERVICE (:8082, two instances)              |
        +--> INVENTORY-SERVICE (:8083) --Feign--> Product        |
        +--> SUPPLIER-SERVICE (:8084)                            |
        +--> USER-SERVICE (:8085)                                |
        +--> PROCUREMENT-SERVICE (:8086) --Feign--> Supplier,     |
        |         |                                  Product, User
        |         | CQRS: CommandGateway -> Aggregate -> Events  |
        |         |       -> Projector -> MySQL read model       |
        |         |       -> Axon Server (Docker) / JPA (local)  |
        +--> PAYMENT-SERVICE (:8087) --Feign--> Procurement       |
        +--> legacy monolith (:8089) for unmatched /api/**       |

Cross-cutting:
  Config Server (:8888)   -> serves config-repo/*.yml to all clients
  Eureka (:8761)          -> service discovery + load balancing
  Zipkin (:9411)          -> Micrometer Tracing (W3C + B3), Feign CLIENT spans
  Prometheus (:9090)      -> scrapes /actuator/prometheus on 908x ports
  Grafana (:3000)         -> file-provisioned datasource + 4 dashboards
  MySQL 8.x               -> six independent databases (3306-3311)
```

**Technology versions:** Java 21, Spring Boot 4.0.9 (monolith 4.1.1), Spring
Cloud 2025.1.4, Resilience4j 2.4.0, Axon 4.13.2, Springdoc 3.1.0, MySQL 8.x,
Prometheus 3.16.0, Grafana 13.3.1, Zipkin 3.5.1. Every Maven application builds
independently — there is no root POM.

### Ports and management endpoints

Actuator is exposed on a **separate management port** (loopback-only in manual
runs, `0.0.0.0` inside containers for Docker health checks) so it never appears
on a public service port.

| Component | App port | Management port | Default URL |
|---|---:|---:|---|
| Angular UI | 4200 | — | http://localhost:4200 |
| API Gateway | 8080 | 9080 | http://localhost:8080 |
| Eureka | 8761 | 9081 | http://localhost:8761 |
| Config Server | 8888 | 9088 | http://localhost:8888 |
| Product Service (instance 1) | 8082 | 9082 | http://localhost:8082 |
| Product Service (instance 2, manual) | 8092 | 9092 | http://localhost:8092 |
| Product Service (instance 2, Docker) | 8082 internal | 9082 internal | container `achat-product-service-2` |
| Inventory Service | 8083 | 9083 | http://localhost:8083 |
| Supplier Service | 8084 | 9084 | http://localhost:8084 |
| User Service | 8085 | 9085 | http://localhost:8085 |
| Procurement Service | 8086 | 9086 | http://localhost:8086 |
| Payment Service | 8087 | 9087 | http://localhost:8087 |
| Legacy monolith (optional) | 8089 | — | http://localhost:8089 |
| Prometheus | 9090 | — | http://localhost:9090 |
| Grafana | 3000 | — | http://localhost:3000 |
| Zipkin | 9411 | — | http://localhost:9411 |
| Axon Server (gRPC / UI) | 8124 / 8024 | — | http://localhost:8024 |
| MySQL (product, inventory, supplier, user, procurement, payment) | 3306, 3307, 3308, 3309, 3310, 3311 | — | `localhost:<port>` |

---

## 2. Deliverables and reports

| Deliverable | Report |
|---|---|
| Full Docker deployment (all apps, DBs, Axon Server, monitoring) | [`DOCKER-DEPLOYMENT-GUIDE.md`](DOCKER-DEPLOYMENT-GUIDE.md) |
| Resilience4j retry / rate limiter / circuit breaker / fallbacks | [`RESILIENCE4J-IMPLEMENTATION-REPORT.md`](RESILIENCE4J-IMPLEMENTATION-REPORT.md) |
| Load balancing across two Product instances | [`LOAD-BALANCING-REPORT.md`](LOAD-BALANCING-REPORT.md) |
| Micrometer + Prometheus metrics | [`MONITORING-METRICS-REPORT.md`](MONITORING-METRICS-REPORT.md) |
| Grafana provisioning, dashboards and screenshots | [`GRAFANA-MONITORING-REPORT.md`](GRAFANA-MONITORING-REPORT.md) |
| Micrometer Tracing + Zipkin (no Sleuth) | [`ZIPKIN-TRACING-REPORT.md`](ZIPKIN-TRACING-REPORT.md) |
| CQRS + Axon in `procurement-service` | [`CQRS-AXON-IMPLEMENTATION-REPORT.md`](CQRS-AXON-IMPLEMENTATION-REPORT.md), [`docs/CQRS-MODULE-CHOICE.md`](docs/CQRS-MODULE-CHOICE.md) |
| Springdoc/OpenAPI and Postman collection | [`SPRINGDOC-API-DOCUMENTATION.md`](SPRINGDOC-API-DOCUMENTATION.md), [`postman/`](postman/) |
| Implementation status and verification boundary | [`docs/MICROSERVICES-IMPLEMENTATION-STATUS.md`](docs/MICROSERVICES-IMPLEMENTATION-STATUS.md) |

---

## 3. Prerequisites and pre-flight checks

### 3.1 Required software

| Requirement | Check command | Notes |
|---|---|---|
| Java 21 | `java -version` | All Spring Boot apps target Java 21. |
| Docker Engine / Desktop + Compose v2.17+ | `docker compose version` | Named build contexts are used for the three infrastructure images. |
| Git | `git --version` | The local Config Server reads the nested `config-repo` Git repository on `main`. |
| Network access | — | Maven Central, npm registry and Docker registries on first build. |
| ~8–12 GB free RAM | — | 10 Java processes, 6 MySQL servers, Axon Server, Grafana, Prometheus, Zipkin, Angular dev server. |
| Node.js 22.12+ / 20.19+ / 24+ | `node -v; npm -v` | Only for the manual Angular run; the Docker image installs its own Node. |
| MySQL client (optional) | `mysql --version` | For manual SQL verification of the read model and event store. |

You do **not** need a local JDK, Maven or Node to run the Docker stack. The
manual path needs Java and (for convenience) the Maven wrappers in each module.

### 3.2 Check that required ports are free

Run this from any PowerShell terminal **before** starting either path:

```powershell
$needed = 3000,3306,3307,3308,3309,3310,3311,4200,8024,8080,8082,8083,8084,8085,8086,8087,8092,8124,8761,8888,9080,9081,9082,9083,9084,9085,9086,9087,9088,9090,9092,9411
$busy = Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue |
        Where-Object { $needed -contains $_.LocalPort } |
        Select-Object -ExpandProperty LocalPort -Unique
if ($busy) { "PORTS IN USE: $($busy -join ', ')" } else { "All required ports are free" }
```

If ports are occupied, stop the owning process (`Get-NetTCPConnection -LocalPort
<port> | Select-Object OwningProcess`, then `Stop-Process -Id <pid>`), or change
only the **host** side of a Compose port mapping. Never change container ports —
the service URLs and health checks assume them.

### 3.3 Security rule

Credentials are supplied through environment variables only. Do **not** commit
`.env` files, passwords, tokens, private keys, connection strings containing
secrets, or real personal/financial data. `.env.example` contains placeholders,
not secrets.

---

## 4. Path A — full stack with Docker Compose (recommended)

This starts everything — six independent MySQL databases, Axon Server, Zipkin,
Prometheus, Grafana, Config Server, Eureka, all seven Spring Boot applications
(including two Product instances), the Gateway and the Angular UI — with one
command.

### 4.1 Configure secrets

From the repository root:

```powershell
Copy-Item .\.env.example .\.env
notepad .\.env
```

Set these three variables in `.env`:

| Variable | Purpose |
|---|---|
| `MYSQL_ROOT_PASSWORD` | Root password for all six MySQL containers. Compose refuses to start if unset. |
| `GRAFANA_ADMIN_USER` | Grafana administrator username. |
| `GRAFANA_ADMIN_PASSWORD` | Grafana administrator password. |

Confirm `.env` is ignored before doing anything else:

```powershell
git status --short -- .env    # should print nothing
```

### 4.2 Build and start

```powershell
docker compose up -d --build
```

Options:

```powershell
docker compose ps                              # status of all 21 services
docker compose logs -f config-server eureka api-gateway
docker compose logs --tail=200 <service-name>  # inspect one service
docker compose config --quiet                  # validate without starting
docker compose config --services               # list the 21 service names
```

First startup is slow (Maven downloads, Flyway initialises six schemas, Axon
Server creates its event store, npm installs Angular packages). Allow **5–10
minutes** before judging health-check results.

### 4.3 Startup order enforced by health checks

1. MySQL containers, Axon Server, Zipkin and Prometheus start independently.
2. Config Server starts after Zipkin. It uses the `native` profile with
   `/config-repo` mounted read-only, so the current working tree (including
   uncommitted YAML edits) is served immediately.
3. Eureka starts after Config Server is healthy.
4. Both Product instances, Inventory, Supplier, User and Procurement start
   after Config Server, Eureka and their databases are healthy. Procurement also
   waits for Axon Server and its Feign dependencies.
5. Payment starts after Procurement.
6. API Gateway starts after all business services.
7. Frontend starts after the Gateway is healthy.
8. Grafana starts after Prometheus is healthy.

### 4.4 Verify the deployment layer by layer

**Container health** — everything should be `healthy` (or `running` while inside
`start_period`):

```powershell
docker compose ps
```

**Actuator health for every Spring app:**

```powershell
$mgmt = 9088,9081,9080,9082,9083,9084,9085,9086,9087
$names = @('config-server','eureka','api-gateway','product-service','inventory-service','supplier-service','user-service','procurement-service','payment-service')
for ($i=0; $i -lt $mgmt.Count; $i++) {
  try {
    $r = Invoke-RestMethod "http://localhost:$($mgmt[$i])/actuator/health" -TimeoutSec 5
    "  {0,-22} {1} => {2}" -f $names[$i], $mgmt[$i], $r.status
  } catch {
    "  {0,-22} {1} => DOWN ({2})" -f $names[$i], $mgmt[$i], $_.Exception.Message
  }
}
# Second Product instance is internal-only:
docker compose exec product-service-2 curl -fsS http://localhost:9082/actuator/health
```

Each should return `{"status":"UP"}`.

**Config Server** serves the current config:

```powershell
Invoke-RestMethod http://localhost:8888/product-service/default | Select-Object -First 1
Invoke-RestMethod http://localhost:8888/api-gateway/default | Select-Object -First 1
```

**Eureka** dashboard at http://localhost:8761. Confirm registrations via API:

```powershell
$apps = (Invoke-RestMethod 'http://localhost:8761/eureka/apps' -TimeoutSec 10).applications.application
$apps | ForEach-Object { "  {0,-22} {1} instance(s)" -f $_.name, @($_.instance).Count }
```

Expected: `API-GATEWAY`, `INVENTORY-SERVICE`, `PAYMENT-SERVICE`,
`PROCUREMENT-SERVICE`, `PRODUCT-SERVICE` (**2 instances**), `SUPPLIER-SERVICE`,
`USER-SERVICE`.

**Axon Server** (CQRS event store): open http://localhost:8024. The overview
should show one connected client (`procurement-service`) via
`axonserver:8124`. After creating an invoice (section 7.8), use **Event Store /
Search** in the UI to see the domain events. Events are persisted in named
volumes `axonserver-data`, `axonserver-events` and `axonserver-log`.

> Axon Server Standard Edition permits non-production use for up to 14 days —
> suitable for a demo/assignment, not continuous production use.

**Zipkin** at http://localhost:9411. Generate traffic first, then:

```powershell
Invoke-RestMethod http://localhost:9411/api/v2/services
```

See section 7.7 for trace verification.

**Prometheus** at http://localhost:9090/targets. Jobs ending in `-docker` should
be UP. Verify via API:

```powershell
$t = (Invoke-RestMethod 'http://localhost:9090/api/v1/targets' -TimeoutSec 20).data.activeTargets
"{0}/{1} targets UP" -f @($t | Where-Object { $_.health -eq 'up' }).Count, $t.Count
$t | ForEach-Object { "  {0,-30} {1}" -f $_.labels.job, $_.health }
```

The older jobs that target `host.docker.internal` belong to the standalone
monitoring stack and may be DOWN when only the root stack is running.

**Grafana** at http://localhost:3000. Sign in with the credentials from `.env`.
The `Prometheus` datasource points at `http://prometheus:9090`; the four
dashboards (`achat-system-overview`, `achat-performance`, `achat-resilience`,
`achat-infrastructure`) are provisioned from files. Verify via API:

```powershell
$user = $env:GRAFANA_ADMIN_USER
$pass = $env:GRAFANA_ADMIN_PASSWORD
$b64 = [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes("$user`:$pass"))
$h = @{ Authorization = "Basic $b64" }
Invoke-RestMethod -Headers $h http://localhost:3000/api/health
Invoke-RestMethod -Headers $h http://localhost:3000/api/datasources | Select-Object name,uid,url
Invoke-RestMethod -Headers $h 'http://localhost:3000/api/search?query=Achat&type=dash-db' | Select-Object uid,title
```

Remember to load `.env` into the current shell first if you use `$env:` in
PowerShell (Compose reads it automatically, but your shell does not):

```powershell
Get-Content .env | Where-Object { $_ -match '^\s*[^#]' } | ForEach-Object {
  $k,$v = $_ -split '=',2; [Environment]::SetEnvironmentVariable($k,$v)
}
```

**Frontend** at http://localhost:4200. The container generates a Docker-specific
proxy that forwards `/api` to `http://api-gateway:8080`.

### 4.5 Stop, restart and preserve data

```powershell
docker compose down          # stop containers; KEEP named volumes and data
docker compose up -d         # start again, reusing volumes/images
docker compose up -d --build  # rebuild images after code changes
docker compose restart <service>
```

**Never use `docker compose down -v`.** The `-v` flag deletes named volumes:
MySQL data, the Axon event store, Grafana state and Prometheus TSDB. Volumes
are reused automatically by `up`.

The standalone monitoring stack still works independently:

```powershell
Push-Location .\monitoring
docker compose up -d
Pop-Location
```

---

## 5. Path B — manual local run without Compose

Use this when you want to run processes directly with the Maven wrappers. Open a
separate PowerShell terminal for each long-running process. Start in this order;
each step has a verification command.

### 5.1 MySQL

Use a local MySQL 8+ instance (the examples below assume root/root on
`localhost:3306`) or the backend's optional container:

```powershell
Push-Location .\backend
docker compose up -d mysql
Pop-Location
```

Create the six databases if they do not exist (Flyway creates tables, not the
databases themselves — `createDatabaseIfNotExist=true` in the JDBC URLs also
creates them automatically):

```powershell
$db = 'product_db','inventory_db','supplier_db','user_db','procurement_db','payment_db'
$db | ForEach-Object { "CREATE DATABASE IF NOT EXISTS $_ CHARACTER SET utf8mb4;" }
```

### 5.2 Legacy monolith (optional; needed for `/api/**` fallback)

```powershell
Push-Location .\backend
.\mvnw.cmd spring-boot:run
Pop-Location
```

Verify: `Invoke-RestMethod http://localhost:8089/actuator/health`.
See [`backend/README.md`](backend/README.md) for its `backend/.env` database
settings and seed-data switch `APP_SEED_ENABLED`.

### 5.3 Config Server

Check the nested repository first:

```powershell
git -C .\config-repo branch --show-current   # must print "main"
git -C .\config-repo status --short
```

The working tree contains management-port, Prometheus, tracing and Gateway
documentation-route settings that are not yet committed on `main`. Start Config
Server with the `native` profile so those exact files are served, just as the
Docker stack does. No commit is required:

```powershell
$repoPath = (Resolve-Path .\config-repo).Path.Replace('\','/')
$env:SPRING_PROFILES_ACTIVE = "native"
$env:SPRING_CLOUD_CONFIG_SERVER_NATIVE_SEARCH_LOCATIONS = "file:$repoPath"
$env:SPRING_CLOUD_CONFIG_SERVER_GIT_CLONE_ON_START = "false"
Push-Location .\infrastructure\config-server
..\mvnw.cmd spring-boot:run
```

If you intentionally use the default Git-backed backend instead, commit the
intended `config-repo/*.yml` files on `main` first; do not stage unrelated edits
or secrets.

Verify:

```powershell
Invoke-RestMethod http://localhost:8888/api-gateway/default
Invoke-RestMethod http://localhost:8888/product-service/default
Invoke-RestMethod http://localhost:9088/actuator/health
```

### 5.4 Eureka

```powershell
$env:CONFIG_SERVER_URL = "http://localhost:8888"
Push-Location .\infrastructure\discovery-server
..\mvnw.cmd spring-boot:run
```

Verify at http://localhost:8761 and
`Invoke-RestMethod http://localhost:9081/actuator/health`.

### 5.5 Business services

For each service, set the environment variables in its own terminal and run its
wrapper. The table gives the exact variable names (from `config-repo/*.yml`);
passwords come from the environment, not committed files. The 908x actuator ports
also come from the working-tree YAML, so complete section 5.3 with the `native`
profile before starting these services.

| Service | Folder | App port | Management port | DB variables |
|---|---|---:|---:|---|
| Product | `product-service/` | 8082 | 9082 | `PRODUCT_DB_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` |
| Inventory | `inventory-service/` | 8083 | 9083 | `INVENTORY_DB_URL`, `INVENTORY_DB_USERNAME`, `INVENTORY_DB_PASSWORD` |
| Supplier | `supplier-service/` | 8084 | 9084 | `SUPPLIER_DB_URL`, `SUPPLIER_DB_USERNAME`, `SUPPLIER_DB_PASSWORD` |
| User | `user-service/` | 8085 | 9085 | `USER_DB_URL`, `USER_DB_USERNAME`, `USER_DB_PASSWORD` |
| Procurement | `procurement-service/` | 8086 | 9086 | `PROCUREMENT_DB_URL`, `PROCUREMENT_DB_USERNAME`, `PROCUREMENT_DB_PASSWORD` |
| Payment | `payment-service/` | 8087 | 9087 | `PAYMENT_DB_URL`, `PAYMENT_DB_USERNAME`, `PAYMENT_DB_PASSWORD` |

Template — edit the six values at the top, then paste into a dedicated terminal
for that service:

```powershell
$ServicePrefix = 'INVENTORY'       # PRODUCT | INVENTORY | SUPPLIER | USER | PROCUREMENT | PAYMENT
$ServiceFolder = 'inventory-service'
$AppPort       = '8083'
$DbName        = 'inventory_db'
$DbUser        = '<your-local-db-user>'
$DbPassword    = '<your-local-db-password>'

$env:CONFIG_SERVER_URL = "http://localhost:8888"
$env:EUREKA_CLIENT_SERVICE_URL_DEFAULT_ZONE = "http://localhost:8761/eureka/"
$env:ZIPKIN_ENDPOINT = "http://localhost:9411/api/v2/spans"
[Environment]::SetEnvironmentVariable("${ServicePrefix}_SERVICE_PORT", $AppPort)
[Environment]::SetEnvironmentVariable("${ServicePrefix}_DB_URL", "jdbc:mysql://localhost:3306/${DbName}?createDatabaseIfNotExist=true&serverTimezone=UTC")
[Environment]::SetEnvironmentVariable("${ServicePrefix}_DB_USERNAME", $DbUser)
[Environment]::SetEnvironmentVariable("${ServicePrefix}_DB_PASSWORD", $DbPassword)
$env:SPRING_DATASOURCE_USERNAME = $DbUser
$env:SPRING_DATASOURCE_PASSWORD = $DbPassword
Push-Location ".\$ServiceFolder"
.\mvnw.cmd clean verify
.\mvnw.cmd spring-boot:run
```

Setting both the `<PREFIX>_DB_*` variables and `SPRING_DATASOURCE_*` is
intentional: Product reads the latter, the other five read the former.

Verify each service on the management port from the table, e.g.
`Invoke-RestMethod http://localhost:9083/actuator/health`, and its presence in
the Eureka dashboard.

**Procurement CQRS note:** locally it uses an embedded JPA event store created
by Flyway migration `V3__axon_event_store.sql` (`AXON_SERVER_ENABLED=false`). To
use an external Axon Server instead, set:

```powershell
$env:AXON_SERVER_ENABLED = "true"
$env:AXON_SERVER_HOST = "<axon-server-host>"   # gRPC port 8124
```

### 5.6 Observability processes (manual path)

Zipkin (standalone executable, no Docker required):

```powershell
java -jar .\monitoring\zipkin\zipkin-server-3.5.1-exec.jar
```

Prometheus (standalone executable is present under `monitoring/prometheus/`):

```powershell
Push-Location .\monitoring\prometheus
.\prometheus-3.16.0.windows-amd64\prometheus.exe --config.file=.\prometheus.yml
```

Grafana: use `monitoring/docker-compose.yml` (Prometheus + Grafana only) and set
the env-only credentials in `monitoring/.env`:

```powershell
Copy-Item .\monitoring\.env.example .\monitoring\.env
notepad .\monitoring\.env
Push-Location .\monitoring
docker compose up -d
Pop-Location
```

> The local `prometheus.yml` scrapes `127.0.0.1:908x`. The Docker
> `prometheus.docker.yml` adds a second set of jobs using Compose service DNS
> names (`*-docker`). Both sets appear in `/targets`; only one set will be UP
> depending on which path you are running.

### 5.7 API Gateway

```powershell
$env:CONFIG_SERVER_URL = "http://localhost:8888"
$env:EUREKA_CLIENT_SERVICE_URL_DEFAULT_ZONE = "http://localhost:8761/eureka/"
$env:MONOLITH_BASE_URL = "http://localhost:8089"
Push-Location .\infrastructure\api-gateway
..\mvnw.cmd spring-boot:run
```

Verify at http://localhost:8080 and
`Invoke-RestMethod http://localhost:9080/actuator/health`.

### 5.8 Angular UI

```powershell
Push-Location .\frontend
npm install
npm start
```

Open http://localhost:4200. `angular.json` loads `proxy.conf.json`, which
forwards `/api/**` unchanged to `http://localhost:8080`. Run only one Angular
dev server for this folder at a time.

### 5.9 Second Product instance (load balancing)

Start a second JVM from the same jar with a different port and instance ID.
Enable Tomcat access logging so you can see which instance served each request:

```powershell
java -jar .\product-service\target\product-service-0.0.1-SNAPSHOT.jar `
  --server.port=8092 `
  --management.server.port=9092 `
  --eureka.instance.instance-id=product-service:8092 `
  --server.tomcat.accesslog.enabled=true `
  --server.tomcat.accesslog.directory=.\monitoring\evidence\logs\product-8092 `
  --server.tomcat.accesslog.prefix=product-8092_ `
  --server.tomcat.accesslog.pattern="%h %l %u %t \"%r\" %s %b %D %{local}p"
```

The `%{local}p` field at the end of each access-log line identifies the instance
that handled the request. See section 7.3 for the verification procedure.

---

## 6. Complete API reference

All paths below are through the Gateway (`{{gatewayUrl}} = http://localhost:8080`)
unless marked *direct*. The Postman collection
[`postman/Achat-Microservices.postman_collection.json`](postman/Achat-Microservices.postman_collection.json)
contains ready-to-run requests for every one of them (7 folders, 63 requests).

### Documentation

| Method | Path |
|---|---|
| GET | `/swagger-ui.html` (Gateway UI) |
| GET | `/v3/api-docs` (Gateway OpenAPI JSON) |
| GET | `/api/product/v3/api-docs` |
| GET | `/api/inventory/v3/api-docs` |
| GET | `/api/supplier/v3/api-docs` |
| GET | `/api/user/v3/api-docs` |
| GET | `/api/procurement/v3/api-docs` |
| GET | `/api/payment/v3/api-docs` |
| GET | `http://localhost:<app-port>/v3/api-docs` (direct, per service) |
| GET | `http://localhost:8888/v3/api-docs` (Config Server, direct) |
| GET | `http://localhost:8761/v3/api-docs` (Eureka, direct) |

### Product Service

| Method | Path |
|---|---|
| GET | `/api/produits` |
| GET | `/api/produits/{id}` |
| POST | `/api/produits` |
| PUT | `/api/produits/{id}` |
| DELETE | `/api/produits/{id}` |
| GET | `/api/categories-produits` |
| POST | `/api/categories-produits` |

### Inventory Service

| Method | Path |
|---|---|
| GET | `/api/stocks` |
| GET | `/api/stocks/{id}` |
| POST | `/api/stocks` |
| PUT | `/api/stocks/{id}` |
| DELETE | `/api/stocks/{id}` |
| PUT | `/api/produits/{productId}/stock/{stockId}` |

### Supplier Service

| Method | Path |
|---|---|
| GET | `/api/fournisseurs` |
| GET | `/api/fournisseurs/{id}` |
| POST | `/api/fournisseurs` |
| PUT | `/api/fournisseurs/{id}` |
| DELETE | `/api/fournisseurs/{id}` |
| PUT | `/api/fournisseurs/{id}/secteurs-activite/{sectorId}` |
| GET | `/api/secteurs-activite` |
| POST | `/api/secteurs-activite` |

### User Service

| Method | Path |
|---|---|
| GET | `/api/operateurs` |
| GET | `/api/operateurs/{id}` |
| POST | `/api/operateurs` |
| PUT | `/api/operateurs/{id}` |
| DELETE | `/api/operateurs/{id}` |

### Procurement Service

| Method | Path |
|---|---|
| GET | `/api/facture/retrieve-all-factures` |
| GET | `/api/facture/retrieve-facture/{id}` |
| POST | `/api/facture/add-facture` |
| PUT | `/api/facture/cancel-facture/{id}` |
| GET | `/api/facture/getFactureByFournisseur/{supplierId}` |
| PUT | `/api/facture/assignOperateurToFacture/{operatorId}/{invoiceId}` |
| GET | *direct* `http://localhost:8086/internal/v1/invoices/{id}/payment-eligibility` |
| GET | *direct* `http://localhost:8086/internal/v1/invoices/total?startDate=YYYY-MM-DD&endDate=YYYY-MM-DD` |

### Payment Service

| Method | Path |
|---|---|
| GET | `/api/reglements` |
| GET | `/api/reglements/{id}` |
| POST | `/api/reglements` |
| PUT | `/api/reglements/{id}` |
| DELETE | `/api/reglements/{id}` |
| GET | `/api/reglements/facture/{invoiceId}` |
| GET | `/api/reglements/revenue?startDate=YYYY-MM-DD&endDate=YYYY-MM-DD` |
| GET | `/api/facture/pourcentageRecouvrement/{startDate}/{endDate}` |
| GET | *direct* `http://localhost:8087/internal/v1/settlements/revenue?startDate=...&endDate=...` |

---

## 7. Testing guide

### 7.1 Unit and integration tests

Each module builds independently. Run these from the repository root:

```powershell
$modules = @(
  'backend','infrastructure','product-service','inventory-service',
  'supplier-service','user-service','procurement-service','payment-service'
)
foreach ($m in $modules) {
  Write-Host "===== $m ====="
  Push-Location $m
  .\mvnw.cmd -B clean verify
  if ($LASTEXITCODE -ne 0) { Write-Host "FAILED: $m" }
  Pop-Location
}
```

Expected results from the last verified run:

| Module | Tests | Failures / errors | Notes |
|---|---:|---:|---|
| `inventory-service` | 19 | 0 | Includes `RemoteCallExecutorTest` (retry/rate-limit/circuit-breaker), `StockServiceTest` fallbacks |
| `procurement-service` | 18 | 0 | Includes 4 `InvoiceAggregateTest` Axon event-sourcing tests and the CQRS runtime endpoint test |
| `payment-service` | 14 | 0 | Includes runtime endpoint tests and ISO date fix for `InvoiceClient` |
| `product-service` | 12 | 0 (1 skipped) | `ProductSchemaMigrationTest` is skipped without Docker (Testcontainers) |
| `supplier-service` | 6 | 0 | |
| `user-service` | 3 | 0 | |
| `config-server` | 1 | 0 | Infra submodule; run via `infrastructure\mvnw.cmd` from `infrastructure/config-server` |
| `backend` (monolith) | 38 | 1 error | `AchatApplicationTests.contextLoads` needs Testcontainers/Docker; expected failure without a Docker daemon |
| `infrastructure/discovery-server`, `infrastructure/api-gateway` | — | — | Compile-only validation (`-DskipTests compile`) |

Testcontainers-based tests require a working Docker Engine. If Docker is
unavailable, report the skipped/failing container tests — a successful compile
alone does not verify database migrations or service startup. The assignment
reports document the exact commands and outcomes used during authoring.

### 7.2 Gateway end-to-end smoke test

With the full stack running, send one request through every route family:

```powershell
$paths = @(
  '/api/produits',
  '/api/categories-produits',
  '/api/stocks',
  '/api/fournisseurs',
  '/api/secteurs-activite',
  '/api/operateurs',
  '/api/facture/retrieve-all-factures',
  '/api/reglements',
  '/api/facture/pourcentageRecouvrement/2026-01-01/2026-12-31'
)
foreach ($p in $paths) {
  try {
    $r = Invoke-WebRequest -Uri ("http://localhost:8080" + $p) -UseBasicParsing -TimeoutSec 20
    "  {0}  {1}" -f $r.StatusCode, $p
  } catch {
    $code = if ($_.Exception.Response) { [int]$_.Exception.Response.StatusCode } else { 'ERR' }
    "  {0}  {1}" -f $code, $p
  }
}
```

Expected: **all 9 return 200**. The last verified run produced exactly that; the
evidence is in `monitoring/evidence/final-e2e-validation.txt`. If the recovery
rate endpoint returns 422, the running Payment jar predates the ISO-date fix in
`InvoiceClient` — rebuild and restart Payment (section 4.5).

### 7.3 Load balancing verification

**Check registration** (both Product instances must be `UP`):

```powershell
$apps = (Invoke-RestMethod 'http://localhost:8761/eureka/apps').applications.application
$p = $apps | Where-Object { $_.name -eq 'PRODUCT-SERVICE' }
"PRODUCT-SERVICE instances: $(@($p.instance).Count)"
@($p.instance) | ForEach-Object { "  $($_.instanceId) $($_.status) port=$($_.port.'$value')" }
```

**Generate traffic** (20 requests through the Gateway):

```powershell
1..20 | ForEach-Object {
  $r = Invoke-WebRequest 'http://localhost:8080/api/produits' -UseBasicParsing -TimeoutSec 10
  "$($_): $($r.StatusCode)"
}
```

**Verify distribution.** In the manual path, check the two Tomcat access logs;
the last field is the local port:

```powershell
Get-Content .\monitoring\evidence\logs\product-8082\product-8082_*.txt |
  Select-String 'GET /produits' | Measure-Object | Select-Object -ExpandProperty Count
Get-Content .\monitoring\evidence\logs\product-8092\product-8092_*.txt |
  Select-String 'GET /produits' | Measure-Object | Select-Object -ExpandProperty Count
```

In Docker, compare the HTTP request counters from each container's actuator:

```powershell
docker compose exec product-service curl -fsS http://localhost:9082/actuator/metrics/http.server.requests
docker compose exec product-service-2 curl -fsS http://localhost:9082/actuator/metrics/http.server.requests
```

Both should have grown by roughly 10. Spring Cloud LoadBalancer distributes in
round-robin order; a 20-request test should split close to 10/10. Detailed
evidence (including 5/5 splits and a failover test) is in
[`LOAD-BALANCING-REPORT.md`](LOAD-BALANCING-REPORT.md) and
`load-balancing-evidence/`.

**Failover test (manual path):**

```powershell
# Stop the second instance, cancel its stale Eureka lease, restart Gateway:
$p = Get-CimInstance Win32_Process -Filter "name='java.exe'" |
     Where-Object { $_.CommandLine -match 'product-service.*8092' }
Stop-Process -Id $p.ProcessId -Force
Invoke-RestMethod -Method Delete 'http://localhost:8761/eureka/apps/PRODUCT-SERVICE/product-service:8092'
# restart the api-gateway process, then repeat 10 requests — all must still be 200
```

### 7.4 Resilience4j verification

The policy chain is
`CircuitBreaker(Retry(RateLimiter(Feign call)))` with **3 attempts / 500 ms**,
**5 requests per second**, a **10-call count-based circuit breaker** (50%
failure threshold, 5 s open state) and fail-closed fallbacks.

Configuration: `config-repo/inventory-service.yml` (`productService`),
`config-repo/procurement-service.yml` (`productService`, `supplierService`,
`userService`), `config-repo/payment-service.yml` (`procurementService`).

**Automated proof:** `RemoteCallExecutorTest` in each caller covers successful
calls, three 500 ms-spaced retries, the sixth call being rejected by the rate
limiter, no retry for 4xx business errors, fallback execution, and circuit
open → blocked → half-open → closed. Run the module tests from 7.1.

**Live proof via Prometheus metrics:**

```powershell
function Prom($q) {
  $u = 'http://localhost:9090/api/v1/query?query=' + [uri]::EscapeDataString($q)
  (Invoke-RestMethod $u -TimeoutSec 20).data.result
}
Prom 'resilience4j_retry_calls_total'
Prom 'resilience4j_circuitbreaker_state'
Prom 'resilience4j_ratelimiter_available_permissions'
```

**Trigger a retry:** stop Product Service (or block port 8082) and call an
endpoint that uses a Feign client, e.g. `POST /api/facture/add-facture` with a
valid product. The call fails three times at 500 ms intervals, the fallback
runs once and the endpoint returns 503. Restart Product Service afterwards.

**Trigger a business rejection (no retry):** create an invoice with a
nonexistent product:

```powershell
$body = '{"montantRemise":0,"montantFacture":0,"archivee":false,"dateCreationFacture":"2026-11-18","fournisseurId":null,"detailsFacture":[{"qteCommandee":3,"pourcentageRemise":10,"produit":{"idProduit":99999}}]}'
try { Invoke-RestMethod -Method Post -Uri 'http://localhost:8080/api/facture/add-facture' -ContentType 'application/json' -Body $body }
catch { "status=$([int]$_.Exception.Response.StatusCode)" }   # expect 404
```

**Trigger the rate limiter:** send six rapid calls through Inventory's
`ProductClient` (e.g. `PUT /api/produits/1/stock/1` six times in one second);
the sixth should be rejected with 503 while the first five succeed. See
[`RESILIENCE4J-IMPLEMENTATION-REPORT.md`](RESILIENCE4J-IMPLEMENTATION-REPORT.md)
for the exact failure-classification table (404 → 404, other 4xx → 422, 5xx →
503 with retry).

### 7.5 Prometheus metrics verification

**Target health:**

```powershell
$t = (Invoke-RestMethod 'http://localhost:9090/api/v1/targets').data.activeTargets
"UP: $(@($t | Where-Object health -eq 'up').Count) / $($t.Count)"
```

Expected (local manual path): **11/11 UP**. Expected (Docker root stack): all
`*-docker` jobs UP. Evidence: `monitoring/prometheus/evidence/targets.txt` and
`monitoring/evidence/final-e2e-validation.txt`.

**Useful PromQL queries** (paste into http://localhost:9090/graph or the
`Prom()` helper above):

```promql
# Request rate per service
sum by (job) (rate(http_server_requests_seconds_count[1m]))

# Status code distribution
sum by (status) (rate(http_server_requests_seconds_count[1m]))

# 5xx error percentage
100 * sum by (job) (rate(http_server_requests_seconds_count{status=~"5.."}[1m]))
  / clamp_min(sum by (job) (rate(http_server_requests_seconds_count[1m])), 0.0001)

# Average and p95 latency
sum by (job) (rate(http_server_requests_seconds_sum[1m]))
  / clamp_min(sum by (job) (rate(http_server_requests_seconds_count[1m])), 0.0001)
histogram_quantile(0.95, sum by (le, job) (rate(http_server_requests_seconds_bucket[1m])))

# JVM heap (MiB) and CPU
sum by (job, instance) (jvm_memory_used_bytes{area="heap"}) / 1024 / 1024
process_cpu_usage

# Database connections
sum by (job) (hikaricp_connections_active)

# Resilience4j
sum by (job, kind) (rate(resilience4j_retry_calls_total[1m]))
resilience4j_circuitbreaker_state
resilience4j_ratelimiter_available_permissions
```

**Direct scrape check:** `Invoke-WebRequest
http://localhost:9086/actuator/prometheus` should return HTTP 200 with metric
families such as `http_server_requests_seconds_count`, `jvm_memory_used_bytes`,
`hikaricp_connections_*` and `resilience4j_*`. See
[`MONITORING-METRICS-REPORT.md`](MONITORING-METRICS-REPORT.md).

### 7.6 Grafana verification

1. Sign in at http://localhost:3000 with the `.env` credentials.
2. **Connections → Data sources:** `Prometheus` (uid `prometheus`), type
   Prometheus, URL `http://prometheus:9090` (or `http://127.0.0.1:9090` for a
   local Grafana process), default, not editable.
3. **Dashboards:** folder `Achat Platform` must contain exactly four dashboards:
   `achat-system-overview`, `achat-performance`, `achat-resilience`,
   `achat-infrastructure`.
4. Generate traffic (7.2) and confirm panels show data: availability stats green,
   request rate non-zero, p95 populated, JVM/CPU present, Resilience4j panels
   populated when resilience traffic has occurred.
5. API verification with the credentials (see section 4.4 for the `$h` header).
6. Reference screenshots: `monitoring/grafana/evidence/screenshots/01-system-overview.png`
   through `04-infrastructure.png`.

**Failure test:** send five failing `POST /api/facture/add-facture` requests
(nonexistent product `99999`). The HTTP status panel should show a 404 spike,
while the 5xx error-rate panel stays at 0 — proving fail-closed handling rather
than fabricated data. See
[`GRAFANA-MONITORING-REPORT.md`](GRAFANA-MONITORING-REPORT.md#43-failure-test).

> Configuration note: the dashboard provider must use
> `path: ${GRAFANA_DASHBOARDS_PATH}` (no `:default` suffix — Grafana
> provisioning does not support it) and `GRAFANA_DASHBOARDS_PATH` must be set to
> `/var/lib/grafana/dashboards`. Otherwise 82 bundled sample dashboards are
> provisioned instead of the four intended ones.

### 7.7 Zipkin tracing verification

All nine services export to Zipkin with `produce: W3C,B3`, `consume:
W3C,B3,B3_MULTI` and sampling `${TRACING_SAMPLING_PROBABILITY:1.0}`.

1. Generate traffic through the **Gateway** (direct service calls do not create
   gateway spans): the invoice lifecycle, an operator assignment, a settlement
   and a stock assignment — see the traffic list in
   [`ZIPKIN-TRACING-REPORT.md`](ZIPKIN-TRACING-REPORT.md#3-verification-procedure).
2. List reporting services:

   ```powershell
   Invoke-RestMethod http://localhost:9411/api/v2/services
   ```

   Expected (9): `api-gateway`, `config-server`, `discovery-server`,
   `inventory-service`, `payment-service`, `procurement-service`,
   `product-service`, `supplier-service`, `user-service`.
3. Find multi-service traces:

   ```powershell
   $traces = Invoke-RestMethod 'http://localhost:9411/api/v2/traces?limit=200'
   $traces | Where-Object { @($_).Count -gt 3 } | Select-Object -First 5 | ForEach-Object { $_[0].traceId }
   ```

   Expected: at least 5 traces with more than 3 spans. A successful invoice
   creation has 7 spans across 4 services (gateway SERVER+CLIENT, procurement
   SERVER, SupplierClient CLIENT + supplier SERVER, ProductClient CLIENT +
   product SERVER). Reference trace ID from authoring:
   `6afd60a9a4ddc9307c752b5f7d2d8ac6`.
4. Inspect one trace:

   ```powershell
   Invoke-RestMethod 'http://localhost:9411/api/v2/trace/6afd60a9a4ddc9307c752b5f7d2d8ac6'
   ```

   Confirm `kind=CLIENT` spans from Feign, parent/child relationships, HTTP
   status, errors and per-span `duration` (microseconds).
5. **Log correlation:** every log line includes `[service,traceId,spanId]`;
   copy a trace ID from a log line into the Zipkin search box.

Screenshots: `monitoring/zipkin/evidence/screenshots/01-trace-waterfall.png`
and `02-search-results.png`.

> If Feign CLIENT spans are missing, check that `io.github.openfeign:feign-micrometer`
> is on the classpath of Inventory, Procurement and Payment. It is an optional
> dependency in Spring Cloud OpenFeign 5.x and was the root cause of missing
> spans before it was added.

### 7.8 CQRS + Axon verification

**Automated:** `mvn -B -f procurement-service/pom.xml test` → 18 tests,
including `InvoiceAggregateTest` (`AggregateTestFixture`) and the runtime test
that asserts an `InvoiceCreatedEvent` is stored in the event store.

**Live REST lifecycle (local path):**

```powershell
$g = 'http://localhost:8080'
$d = 'http://localhost:8086'
$body = '{"montantRemise":0,"montantFacture":0,"archivee":false,"dateCreationFacture":"2026-11-18","fournisseurId":null,"detailsFacture":[{"qteCommandee":3,"pourcentageRemise":10,"produit":{"idProduit":1}}]}'
$created = Invoke-RestMethod -Method Post -Uri "$g/api/facture/add-facture" -ContentType 'application/json' -Body $body
$id = $created.idFacture
"created id=$id total=$($created.montantFacture) discount=$($created.montantRemise)"
Invoke-RestMethod "$g/api/facture/retrieve-facture/$id" | Select-Object idFacture,archivee
Invoke-WebRequest -Method Put -Uri "$g/api/facture/assignOperateurToFacture/1/$id" -UseBasicParsing
Invoke-RestMethod "$d/internal/v1/invoices/$id/payment-eligibility"
Invoke-RestMethod "$d/internal/v1/invoices/total?startDate=2026-11-01&endDate=2026-11-30"
Invoke-WebRequest -Method Put -Uri "$g/api/facture/cancel-facture/$id" -UseBasicParsing
Invoke-RestMethod "$g/api/facture/retrieve-facture/$id" | Select-Object idFacture,archivee,dateDerniereModificationFacture
Invoke-RestMethod "$d/internal/v1/invoices/$id/payment-eligibility"
```

Expected: creation returns the pre-assigned numeric ID and product snapshot;
eligibility is `true` before cancel and `false` with `INVOICE_ARCHIVED` after;
`archivee=1` after cancel. (Evidence:
`monitoring/evidence/cqrs-live-verification.txt`.)

**Local event store and read model (JPA mode):**

```powershell
mysql -uroot -proot -D procurement_db -e "SELECT global_index, aggregate_identifier, sequence_number, type, payload_type FROM domain_event_entry WHERE aggregate_identifier='3' ORDER BY sequence_number;"
mysql -uroot -proot -D procurement_db -e "SELECT id_facture, montant_facture, montant_remise, archivee FROM invoices WHERE id_facture=3;"
mysql -uroot -proot -D procurement_db -e "SELECT id, invoice_id, operator_id FROM invoice_operator_assignments WHERE invoice_id=3;"
mysql -uroot -proot -D procurement_db -e "SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank;"
```

On Windows the MySQL client used during authoring was at
`C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe`. Expected events for
aggregate `3`: `InvoiceCreatedEvent` (seq 0), `OperatorAssignedEvent` (seq 1),
`InvoiceCancelledEvent` (seq 2); read model `montant_facture=27`,
`montant_remise=3`, `archivee=1`, `operator_id=1`; Flyway V1/V2/V3 all successful.
Evidence: `monitoring/evidence/cqrs-event-store-evidence.txt`.

**Docker mode:** events are stored in Axon Server, not in the MySQL
`domain_event_entry` table. Open http://localhost:8024, search the Event Store
for the aggregate ID and confirm the same three events in order. Detailed
rationale: [`CQRS-AXON-IMPLEMENTATION-REPORT.md`](CQRS-AXON-IMPLEMENTATION-REPORT.md).

### 7.9 Swagger / OpenAPI verification

```powershell
$urls = @(
  'http://localhost:8080/v3/api-docs',
  'http://localhost:8080/api/product/v3/api-docs',
  'http://localhost:8080/api/inventory/v3/api-docs',
  'http://localhost:8080/api/supplier/v3/api-docs',
  'http://localhost:8080/api/user/v3/api-docs',
  'http://localhost:8080/api/procurement/v3/api-docs',
  'http://localhost:8080/api/payment/v3/api-docs'
)
foreach ($u in $urls) {
  try {
    $s = Invoke-RestMethod $u -TimeoutSec 15
    "  {0} -> openapi={1}, paths={2}" -f $u, $s.openapi, @($s.paths.PSObject.Properties).Count
  } catch { "  {0} -> {1}" -f $u, $_.Exception.Message }
}
```

Each returns HTTP 200 with OpenAPI 3.1.0. Swagger UI is at
`/swagger-ui.html` (gateway and each service). Live probe evidence:
`monitoring/evidence/springdoc-live-probe.txt`.

> Local caveat: the Gateway doc routes are currently uncommitted in
> `config-repo/api-gateway.yml`. Follow section 5.3 and start Config Server with
> the `native` profile; otherwise the Git-backed server serves the committed
> version and these `/api/<service>/v3/api-docs` routes return 404. Committing the
> file on `main` is the alternative, but is not required for the native profile.

### 7.10 Postman collection

1. Open [`postman/Achat-Microservices.postman_collection.json`](postman/Achat-Microservices.postman_collection.json)
   in Postman (`Import → File`).
2. Collection variables are preset: `gatewayUrl=http://localhost:8080`, plus
   direct URLs for all six services and an empty `bearerToken` placeholder
   (authentication is not implemented — do not treat it as a security control).
3. Run a folder with the Collection Runner. Suggested order: `00 - Documentation`
   → `01 - Product Service` → `02 - Inventory Service` → `03 - Supplier Service`
   → `04 - User Service` → `05 - Procurement Service` → `06 - Payment Service`.
4. Seed data first (supplier id 1, operator id 1, product id 1, stock id 1)
   before running the invoice/settlement requests that reference them.

### 7.11 Scenario console, CLI runner and Newman

All automation lives in [`scripts/`](scripts) and requires a **running** stack.
Full usage and safety notes: [`scripts/README.md`](scripts/README.md).

**Browser console (recommended for the live demo).**

```powershell
.\scripts\demo-console.ps1          # http://localhost:5055
```

The page lists every scenario with a Run button. Disruptive scenarios
(`service-down`, `db-down`, `network-cut`, `timeout-pause`) ask for confirmation
and auto-restore the affected container. Every run writes JSON evidence to
`monitoring/evidence/demo-runs/`.

**CLI runner (same scenario engine, headless).**

```powershell
.\scripts\run-scenarios.ps1 -List
.\scripts\run-scenarios.ps1 -Scenario all                       # safe suite
.\scripts\run-scenarios.ps1 -Scenario service-down              # disruptive
.\scripts\run-scenarios.ps1 -Scenario db-down -Target mysql-product
.\scripts\run-scenarios.ps1 -Scenario network-cut -Target product-service
.\scripts\run-scenarios.ps1 -Scenario timeout-pause -Target product-service
.\scripts\run-scenarios.ps1 -Scenario restore-all
```

The safe suite is `status`, `happy-path`, `cqrs-lifecycle`, `load-balancing`,
`bad-request-no-retry`, `rate-limiter-burst` and `observability`. Exit code is `0`
only when every executed scenario passes.

**Automated API assertions (Newman / Postman).**

[`postman/Achat-Automated-Scenarios.postman_collection.json`](postman/Achat-Automated-Scenarios.postman_collection.json)
contains health/discovery checks, the happy path, the CQRS lifecycle, negative
cases and observability assertions.

```powershell
.\scripts\run-newman.ps1                    # uses npx, no global install
.\scripts\run-newman.ps1 -UseGlobalNewman   # after npm i -g newman newman-reporter-htmlextra
```

JSON and HTML reports go to `monitoring/evidence/newman/`.

**CI/CD and Kanban.**

- [`.github/workflows/ci.yml`](.github/workflows/ci.yml) builds and tests every
  Maven module plus the Angular frontend.
- [`.github/workflows/docker-images.yml`](.github/workflows/docker-images.yml)
  builds and publishes all Docker images to GHCR.
- [`.github/workflows/demo-smoke.yml`](.github/workflows/demo-smoke.yml) runs the
  Newman scenarios manually against a reachable deployment.
- [`docs/KANBAN.md`](docs/KANBAN.md) is the repo-tracked Kanban, mapped to the
  assignment deliverables; issue templates and labels are under `.github/`.

> The workflows require the repository to be pushed to GitHub. They are authored
> and statically validated but not executed in this environment.

---

## 8. Troubleshooting

| Symptom | Likely cause / fix |
|---|---|
| `Set MYSQL_ROOT_PASSWORD in .env` at startup | `.env` is missing or the variable is empty. Copy `.env.example` and set real values. |
| `Get "https://...": no matching manifest` | Image tag unavailable on this platform. Re-run `docker compose pull` with network access. |
| Maven "Non-resolvable parent POM" in infrastructure images | Compose v2.17+ is required for the `infra-parent` named context. Check `docker compose version`. |
| App `unhealthy` but the port answers | Actuator bound to `127.0.0.1`. Verify `MANAGEMENT_SERVER_ADDRESS: 0.0.0.0` in the root Compose file; do not remove that override. |
| Config client gets 404 or stale config | Config Server must use the `native` profile for this working tree (Docker does this automatically; local command in section 5.3). In Git-backed mode only files committed on `main` are served. Check `docker compose logs config-server` and `curl http://localhost:8888/<service>/default`. |
| Config changes not visible | Clients load config only at startup. Restart the affected service (`docker compose restart <service>`), then verify `Invoke-RestMethod http://localhost:8888/<service>/default`. |
| MySQL connection refused / access denied | Confirm the DB container is healthy and `MYSQL_ROOT_PASSWORD` matches `.env`. Container URLs use DNS names such as `mysql-product:3306`, never `localhost`. |
| Flyway validation error | JPA entities and committed migrations disagree. Check `docker compose logs <service>`; do not edit migration files just to make startup pass. |
| Procurement cannot reach Axon Server | Confirm `AXON_SERVER_ENABLED=true`, `AXON_SERVER_HOST=axonserver`, gRPC `axonserver:8124`, UI `axonserver:8024`, and that `achat-axonserver` is healthy. |
| Prometheus `*-docker` targets DOWN | Management endpoints are on 908x, not the service ports. Check `curl http://localhost:9086/actuator/prometheus` from the host. |
| Grafana has no data | Check the `Prometheus` datasource URL (`http://prometheus:9090`) and that `*-docker` jobs are UP. Dashboards use the `job` label dynamically. |
| Grafana provisioned 82 sample dashboards | `GRAFANA_DASHBOARDS_PATH` is unset or the provider uses an unsupported `:default` suffix. Use `path: ${GRAFANA_DASHBOARDS_PATH}`. |
| Zipkin has no traces | Ensure traffic went through the Gateway and `ZIPKIN_ENDPOINT` points to `zipkin`, not `localhost`. Zipkin uses in-memory storage; traces reset on container recreation. |
| No Feign CLIENT spans | Add `io.github.openfeign:feign-micrometer` to Inventory, Procurement and Payment. |
| Gateway recovery-rate endpoint returns 422 | Running Payment jar predates the `InvoiceClient` ISO-date fix. Rebuild and restart Payment; verify 200 with value ≈21.276596. |
| Frontend API calls fail | Container proxy targets `api-gateway:8080`; confirm the Gateway is healthy. Legacy monolith calls need it on the host at 8089 (`host.docker.internal`). |
| Host port already allocated | Another process owns one of the ports in section 3.2. Stop it or change only the **host** side of the mapping. |
| Monolith `contextLoads` test fails | Testcontainers requires a working Docker Engine. Expected without a daemon; report it rather than treating it as an application defect. |

---

## 9. Appendix — environment variables, evidence and file map

### 9.1 Environment variable reference

| Variable | Used by | Purpose |
|---|---|---|
| `MYSQL_ROOT_PASSWORD` | Compose, all six MySQL containers and Spring DB passwords | Required; Compose refuses to start without it. |
| `GRAFANA_ADMIN_USER`, `GRAFANA_ADMIN_PASSWORD` | Grafana container | Required; no default password is committed. |
| `CONFIG_SERVER_URL`, `SPRING_CONFIG_IMPORT` | All Spring clients | Config Server location; Compose overrides with `http://config-server:8888`. |
| `EUREKA_CLIENT_SERVICE_URL_DEFAULT_ZONE` | Eureka clients | Compose uses `http://eureka:8761/eureka/`. |
| `ZIPKIN_ENDPOINT` | All tracing services | Compose uses `http://zipkin:9411/api/v2/spans`. |
| `TRACING_SAMPLING_PROBABILITY` | All tracing services | Default `1.0` (100% sampling for the demo). |
| `<SERVICE>_DB_URL`, `<SERVICE>_DB_USERNAME`, `<SERVICE>_DB_PASSWORD` | Each business service in the manual path | DB connection; Compose injects container DNS names. |
| `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | Product and Compose services | Overrides datasource credentials. |
| `AXON_SERVER_ENABLED`, `AXON_SERVER_HOST` | Procurement | `false` = local JPA event store; `true` + host = Axon Server. |
| `MONOLITH_BASE_URL` | Gateway | Only used by the legacy `/api/**` fallback route. |
| `MANAGEMENT_SERVER_ADDRESS` | All apps in Compose | Set to `0.0.0.0` so actuator health checks work in containers. |
| `PROMETHEUS_URL`, `GRAFANA_DASHBOARDS_PATH` | Grafana provisioning | `http://prometheus:9090` and `/var/lib/grafana/dashboards`. |

### 9.2 Evidence index

| Area | Location |
|---|---|
| Final end-to-end validation | `monitoring/evidence/final-e2e-validation.txt` |
| CQRS live lifecycle and SQL | `monitoring/evidence/cqrs-live-verification.txt`, `cqrs-event-store-evidence.txt` |
| Springdoc live probe | `monitoring/evidence/springdoc-live-probe.txt` |
| Service logs | `monitoring/evidence/logs/` |
| Load balancing | `load-balancing-evidence/` (Eureka XML, access logs, screenshots, request results) |
| Prometheus | `monitoring/prometheus/evidence/` (targets, metric families, dashboard query checks) |
| Grafana | `monitoring/grafana/evidence/` and `evidence/screenshots/` |
| Zipkin | `monitoring/zipkin/evidence/` and `evidence/screenshots/` |
| Demo scenario runs | `monitoring/evidence/demo-runs/` (timestamped JSON per run) |
| Newman automated tests | `monitoring/evidence/newman/` (JSON + HTML reports) |

### 9.3 Key files

| File | Role |
|---|---|
| `docker-compose.yml`, `.env.example`, `DOCKER-DEPLOYMENT-GUIDE.md` | Full stack deployment |
| `monitoring/docker-compose.yml`, `monitoring/.env.example` | Standalone Prometheus + Grafana + Zipkin |
| `config-repo/*.yml` | Centralized configuration for every service |
| `monitoring/prometheus/prometheus.yml`, `prometheus.docker.yml` | Local and container scrape jobs |
| `monitoring/grafana/provisioning/`, `monitoring/grafana/dashboards/` | Datasource + four dashboards |
| `procurement-service/src/main/resources/db/migration/V3__axon_event_store.sql` | Axon JPA event-store schema for local mode |
| `procurement-service/src/main/java/.../cqrs/` | Aggregate, commands, events, projector, query handlers |
| `postman/Achat-Microservices.postman_collection.json` | 63 ready-to-run API requests |
| `postman/Achat-Automated-Scenarios.postman_collection.json` | Assertion-based happy path, CQRS, negative and observability checks |
| `scripts/demo-console.ps1`, `scripts/run-scenarios.ps1` | Browser and CLI scenario runners |
| `scripts/run-newman.ps1` | Newman report generator |
| `docs/KANBAN.md` | Repo-tracked Kanban mapped to the assignment |
| `docs/migration/` | Target architecture, migration plan and development standards |

### 9.4 Further documentation

- [Team development guide](TEAM-DEVELOPMENT-GUIDE.md)
- [Docker deployment guide](DOCKER-DEPLOYMENT-GUIDE.md)
- [Demo and test automation](scripts/README.md)
- [Kanban](docs/KANBAN.md)
- [Infrastructure startup and Gateway details](infrastructure/README.md)
- [Monolith setup and API limitations](backend/README.md)
- [Angular setup and troubleshooting](frontend/README.md)
- [Product Service setup and migration status](product-service/README.md)
- [Inventory Service](inventory-service/README.md)
- [Supplier Service](supplier-service/README.md)
- [User Service](user-service/README.md)
- [Procurement Service (CQRS + Axon)](procurement-service/README.md)
- [Payment Service](payment-service/README.md)
- [Migration architecture and validation documents](docs/migration/)
