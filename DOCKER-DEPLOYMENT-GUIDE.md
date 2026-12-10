# Docker Deployment Guide — Achat Platform

This guide deploys the **entire** platform from the repository root with one
Compose command: six independent MySQL databases, Axon Server, Zipkin,
Prometheus, Grafana, Config Server, Eureka, all seven Spring Boot services
(including a second Product Service instance), the API Gateway, and the Angular
development server.

## 1. Prerequisites

- Docker Engine / Docker Desktop with **Docker Compose v2.17+** (BuildKit named
  contexts are used for the three infrastructure images). `docker compose version`
  should report v2.17 or newer; the authoring environment had v5.6.1.
- Network access on first build: Maven Central (Spring Boot 4.0.9 / Spring Cloud
  2025.1.4 artifacts), npm registry, and the Docker image registries.
- Roughly 8–12 GB of free memory: 10 Java processes, 6 MySQL servers, Axon
  Server, Grafana, Prometheus, Zipkin, and the Angular dev server run together.
- Free host ports: see the table in section 4. The legacy monolith on 8089 is
  **optional**; it is only used by the gateway's fallback route.

You do **not** need a local JDK, Maven, or Node installation to run the stack.

## 2. Configure secrets

From the repository root:

```powershell
Copy-Item .\.env.example .\.env
notepad .\.env
```

Set:

- `MYSQL_ROOT_PASSWORD` — root password for all six MySQL containers. The
  Compose file refuses to start if it is unset (`${MYSQL_ROOT_PASSWORD:?...}`).
- `GRAFANA_ADMIN_USER` / `GRAFANA_ADMIN_PASSWORD` — Grafana administrator
  credentials. They are also injected as environment variables; no password is
  baked into Compose or into the provisioning files.

`.env` is local configuration and must not be committed. (Verify it is ignored
by `git status` before committing anything.) The values in `.env.example` are
placeholders and are **not** secrets.

## 3. Start everything

```powershell
docker compose up -d --build
```

That single command builds all Java/Angular images and starts the whole stack.
Follow progress with:

```powershell
docker compose ps
docker compose logs -f config-server eureka api-gateway
```

First startup is slow: Maven dependencies are downloaded, Flyway initialises six
schemas, Axon Server creates its event store, and npm installs Angular packages.
Allow 5–10 minutes before judging health check results.

### Startup order enforced by health checks

1. MySQL containers, Axon Server, Zipkin, and Prometheus start independently.
2. Config Server starts after Zipkin; it serves `config-repo` using the **native**
   profile (see note below).
3. Eureka starts after Config Server is healthy.
4. Product (both instances), Inventory, Supplier, User, and Procurement start
   after Config Server, Eureka, and their databases are healthy. Procurement also
   waits for Axon Server and its Feign dependencies.
5. Payment starts after Procurement.
6. API Gateway starts after all business services.
7. Frontend starts after the gateway is healthy.
8. Grafana starts after Prometheus is healthy.

> **Config Server deviation:** the local run uses the Git backend. In Docker the
> container uses `SPRING_PROFILES_ACTIVE=native` with `/config-repo` bind-mounted
> read-only, so the current working tree—including uncommitted YAML edits by
> teammates—is served immediately. Commit intended configuration changes to
> `config-repo` to make them durable. The existing
> `monitoring/docker-compose.yml` remains usable standalone for host-process
> monitoring; the root stack mounts the same Prometheus config file, which now
> contains an additional set of `*-docker` jobs.

## 4. Host ports

| Component | Container | Host URL / ports |
|---|---|---|
| Angular UI | `achat-frontend` | http://localhost:4200 |
| API Gateway | `achat-api-gateway` | http://localhost:8080 , Actuator 9080 |
| Eureka | `achat-eureka` | http://localhost:8761 , Actuator 9081 |
| Config Server | `achat-config-server` | http://localhost:8888 , Actuator 9088 |
| Product Service | `achat-product-service` | http://localhost:8082 , Actuator 9082 |
| Product Service #2 | `achat-product-service-2` | internal only (8082 / 9082 on `achat-net`) |
| Inventory | `achat-inventory-service` | http://localhost:8083 , Actuator 9083 |
| Supplier | `achat-supplier-service` | http://localhost:8084 , Actuator 9084 |
| User | `achat-user-service` | http://localhost:8085 , Actuator 9085 |
| Procurement | `achat-procurement-service` | http://localhost:8086 , Actuator 9086 |
| Payment | `achat-payment-service` | http://localhost:8087 , Actuator 9087 |
| Zipkin | `achat-zipkin` | http://localhost:9411 |
| Prometheus | `achat-prometheus` | http://localhost:9090 |
| Grafana | `achat-grafana` | http://localhost:3000 |
| Axon Server UI / gRPC | `achat-axonserver` | http://localhost:8024 / 8124 |
| MySQL (product → payment) | `achat-mysql-*` | 3306, 3307, 3308, 3309, 3310, 3311 |

Management ports are published for verification convenience. They are bound to
`0.0.0.0` inside the containers because the repository defaults bind Actuator to
`127.0.0.1`, which would make Docker health checks unreachable. Restrict these
ports in a real deployment.

## 5. Verify the deployment

### 5.1 Containers and health

```powershell
docker compose ps
docker compose ps --format json
```

Every service should show `healthy` (or `running` for services still inside
`start_period`). If a service is `unhealthy`, inspect it:

```powershell
docker compose logs --tail=200 <service-name>
```

### 5.2 Actuator health (per app)

```powershell
$urls = @(
  'http://localhost:9088/actuator/health',  # config-server
  'http://localhost:9081/actuator/health',  # eureka
  'http://localhost:9080/actuator/health',  # api-gateway
  'http://localhost:9082/actuator/health',  # product-service
  'http://localhost:9083/actuator/health',  # inventory-service
  'http://localhost:9084/actuator/health',  # supplier-service
  'http://localhost:9085/actuator/health',  # user-service
  'http://localhost:9086/actuator/health',  # procurement-service
  'http://localhost:9087/actuator/health'   # payment-service
)
$urls | ForEach-Object { "$_ => $((Invoke-WebRequest -UseBasicParsing $_).Content)" }
```

Each should return `{"status":"UP"}`. The second Product instance can be checked
from inside the network:

```powershell
docker compose exec product-service-2 curl -fsS http://localhost:9082/actuator/health
```

The Spring images install `curl` specifically for Actuator health checks. For
Axon Server, Zipkin, Prometheus, and Grafana, health checks try `wget`/`curl`
and fall back to a TCP probe; a minimal image with neither a shell nor those
tools can report `unhealthy` even when the HTTP UI responds. In that case use
the manual URL checks in the following sections as the source of truth.

### 5.3 Config Server and Eureka

- Config Server serves the native repository, e.g.
  http://localhost:8888/product-service/default should include the Product DB
  and Eureka settings.
- Eureka dashboard: http://localhost:8761. Confirm registrations for
  `API-GATEWAY`, `PRODUCT-SERVICE` (**two** instances), `INVENTORY-SERVICE`,
  `SUPPLIER-SERVICE`, `USER-SERVICE`, `PROCUREMENT-SERVICE`, and
  `PAYMENT-SERVICE`.
- Load balancing evidence: call a Product endpoint through the gateway several
  times and check both Eureka instances receive traffic:
  `http://localhost:8080/api/produits`.

### 5.4 Axon Server (CQRS event store)

- UI: http://localhost:8024. The overview should show one connected client
  (`procurement-service`) on `axonserver:8124`.
- Use the UI's **Event Store / Search** page after creating a procurement invoice
  through `http://localhost:8080/api/facture/**` to see stored events.
- Event data is persisted in the named volumes `axonserver-data` and
  `axonserver-events` (plus `axonserver-log` for replication logs).
- Axon Server's Standard Edition licence permits non-production use for up to
  14 days; it is suitable for this assignment/demo, not continuous production
  use.

### 5.5 Zipkin tracing

- UI: http://localhost:9411.
- Generate traffic through the gateway (for example a Product or Procurement
  call), click **Run Query**, and confirm spans from gateway and downstream
  services. All services are configured with
  `ZIPKIN_ENDPOINT=http://zipkin:9411/api/v2/spans`.

### 5.6 Prometheus and Grafana

- Prometheus targets: http://localhost:9090/targets. Jobs ending in `-docker`
  (for example `product-service-docker` with both Product instances) should be
  `UP`. The older `*-docker.internal`-style jobs targeting
  `host.docker.internal` belong to the standalone monitoring stack and may show
  as `DOWN` when only the root stack is running.
- Grafana: http://localhost:3000, sign in with the credentials from `.env`.
  The `Prometheus` datasource uses `http://prometheus:9090` and the dashboards
  in `monitoring/grafana/dashboards` are provisioned automatically. Grafana
  state is stored in the `grafana-data` volume; Prometheus TSDB in
  `prometheus-data`.

### 5.7 Frontend

Open http://localhost:4200. The container generates a Docker-specific proxy
config that forwards `/api` to `http://api-gateway:8080`, avoiding the committed
`localhost:8080` proxy target that would point at the frontend container itself.

## 6. Stop, restart, and preserve data

```powershell
# Stop and remove containers/networks, KEEP all named volumes and data:
docker compose down

# Start again using the existing volumes/images:
docker compose up -d

# Rebuild images after code changes:
docker compose up -d --build
```

**Never use `docker compose down -v`** — the `-v` flag deletes named volumes
(MySQL data, Axon event store, Grafana and Prometheus data). Volumes are also
not recreated by `up`; they are reused automatically.

To remove only one service's containers: `docker compose stop <service>` /
`docker compose start <service>`.

## 7. Troubleshooting

| Symptom | Likely cause / fix |
|---|---|
| `Set MYSQL_ROOT_PASSWORD in .env` at startup | `.env` is missing or the variable is empty. Copy `.env.example` and set real values. |
| `Get "https://...": ...` / no matching manifest | Image tag unavailable on the host platform. The pinned tags were checked via registry metadata; re-run `docker compose pull` with network access. |
| Maven build fails with "Non-resolvable parent POM" | The infrastructure images need Compose v2.17+ so the `infra-parent` named context is available. Check `docker compose version`. |
| App `unhealthy`, but the port answers | Actuator is bound to `127.0.0.1`. Verify `MANAGEMENT_SERVER_ADDRESS: 0.0.0.0` is set (it is in the root Compose file). Do not remove that override. |
| Config client fails with 404 from Config Server | Config Server must run with the `native` profile and `/config-repo` mounted. Check `docker compose logs config-server` and `curl http://localhost:8888/<service>/default`. |
| Config changes not visible | Clients load config only at startup. Restart the affected service (`docker compose restart <service>`); commit intended changes to `config-repo`. |
| MySQL connection refused / access denied | Confirm the DB container is healthy and `MYSQL_ROOT_PASSWORD` matches `.env`. DB URLs use container DNS names such as `mysql-product:3306`, never `localhost`. |
| Flyway validation error | The JPA schema and committed migrations disagree. Review `docker compose logs <service>`; do not modify migration files just to make Docker start. |
| Procurement cannot reach Axon Server | Confirm `AXON_SERVER_ENABLED=true`, `AXON_SERVER_HOST=axonserver` and that `achat-axonserver` is healthy. gRPC uses `axonserver:8124`, UI `axonserver:8024`. |
| Prometheus `-docker` targets DOWN | Management endpoints are on 908x, not the service ports. Check `curl http://localhost:9086/actuator/prometheus` from the host and Prometheus logs. |
| Grafana has no data | Check the `Prometheus` datasource URL (`http://prometheus:9090`) and that `*-docker` jobs are UP. Dashboards use the `job` label dynamically. |
| Zipkin has no traces | Ensure traffic went through the gateway and `ZIPKIN_ENDPOINT` points to `zipkin`, not `localhost`. Zipkin uses in-memory storage; traces reset on container recreation. |
| Frontend API calls fail | The container proxy targets `api-gateway:8080`; confirm the gateway is healthy. Calls to the legacy monolith need it running on the host at 8089 (`host.docker.internal`). |
| Host port already allocated | Another process owns 3306–3311, 8080–8087, 8761, 8888, 4200, 8024, 8124, 9090, 9411, or 3000. Stop it or change the **host** side of the port mapping; never change container ports. |

## 8. Authoring validation note

The Docker CLI was installed in the authoring environment (Docker 29.9.2,
Compose v5.6.1), but the **Docker daemon was unavailable**
(`docker info` could not connect to `dockerDesktopLinuxEngine`). No image was
built and no container was started. Validation was therefore static:

- `docker compose config --quiet` passed with test secret values.
- `docker compose config --format json` confirmed 21 services, all attached to
  `achat-net`, all with health checks, and the `infra-parent` named contexts
  resolved to `./infrastructure`.
- `monitoring/prometheus/prometheus.docker.yml` was parsed successfully as YAML.

The Dockerfiles follow the verified Maven coordinates (`<artifactId>-0.0.1-SNAPSHOT.jar`)
and the module pom locations in this repository. Runtime verification on a
machine with a running Docker daemon is still required.
