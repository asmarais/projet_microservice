# Demo and test automation

These scripts run predefined scenarios against a **running** Achat platform. They
are safe by design: only known Docker Compose services are stopped/started/paused,
and disruptive scenarios restore the service afterwards.

## 1. Browser console (recommended for demos)

```powershell
# from the repository root
.\scripts\demo-console.ps1
```

Opens `http://localhost:5055`. The page lists every scenario:

- Status / health check
- Happy path end-to-end
- CQRS lifecycle
- Load balancing
- Bad request (no retry)
- Rate limiter burst
- Service down (product-service)
- Database down (choose `mysql-*` target)
- Network cut (choose service target)
- Timeout/pause
- Observability
- Restore all

Each run writes a JSON evidence file to
`monitoring/evidence/demo-runs/<timestamp>-<scenario>.json`.

Disruptive scenarios are marked and ask for confirmation. They auto-restart,
unpause, or reconnect services in a `finally` block.

## 2. CLI runner

```powershell
# list scenarios
.\scripts\run-scenarios.ps1 -List

# run one safe scenario
.\scripts\run-scenarios.ps1 -Scenario happy-path

# run the safe suite (status, happy path, CQRS, LB, bad request, rate limiter, observability)
.\scripts\run-scenarios.ps1 -Scenario all

# disruptive scenarios (explicit)
.\scripts\run-scenarios.ps1 -Scenario service-down
.\scripts\run-scenarios.ps1 -Scenario db-down -Target mysql-product
.\scripts\run-scenarios.ps1 -Scenario network-cut -Target product-service
.\scripts\run-scenarios.ps1 -Scenario timeout-pause -Target product-service

# always restore after manual experiments
.\scripts\run-scenarios.ps1 -Scenario restore-all
```

Exit code is `0` only when every executed scenario passes.

## 3. Newman automated API tests

The Postman collection
`postman/Achat-Automated-Scenarios.postman_collection.json` contains automated
assertions for the happy path, CQRS lifecycle, negative cases, and
observability.

```powershell
# requires Node.js; uses npx, no global install needed
.\scripts\run-newman.ps1

# or, after: npm install -g newman newman-reporter-htmlextra
.\scripts\run-newman.ps1 -UseGlobalNewman
```

Reports go to `monitoring/evidence/newman/`.

## 4. Environment overrides

The scripts read optional environment variables:

| Variable | Default |
|---|---|
| `GATEWAY_URL` | `http://localhost:8080` |
| `PROMETHEUS_URL` | `http://localhost:9090` |
| `GRAFANA_URL` | `http://localhost:3000` |
| `ZIPKIN_URL` | `http://localhost:9411` |
| `EUREKA_URL` | `http://localhost:8761` |
| `AXON_URL` | `http://localhost:8024` |
| `CONFIG_URL` | `http://localhost:8888` |
| `CONFIG_HEALTH_URL` | `http://localhost:9088/actuator/health` |
| `EUREKA_HEALTH_URL` | `http://localhost:9081/actuator/health` |
| `GATEWAY_HEALTH_URL` | `http://localhost:9080/actuator/health` |
| `ZIPKIN_HEALTH_URL` | `$ZIPKIN_URL/health` |
| `AXON_HEALTH_URL` | `$AXON_URL/actuator/health` |

## 5. Safety notes

- Do **not** run `docker compose down -v`; it deletes MySQL, Axon, Grafana, and
  Prometheus volumes.
- `db-down` restarts the affected DB and service automatically.
- `network-cut` reconnects the container to the Compose network and restarts the
  service automatically.
- If a run is interrupted, run `.\scripts\run-scenarios.ps1 -Scenario restore-all`.
