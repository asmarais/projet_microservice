# Kanban — Achat Microservices Assignment

This is the repository-tracked Kanban. For the GitHub UI board, create a
**GitHub Project (v2)** and use the same columns/cards. The board is intentionally
simple: every card maps to a deliverable in the assignment.

## Board columns

| Column | Meaning |
|---|---|
| **Backlog** | Not started / future improvements |
| **To Do** | Planned for the current iteration |
| **In Progress** | Actively being implemented |
| **In Review** | Implementation done, verification/report pending |
| **Done** | Implemented + verified + documented |

## Cards

| ID | Card | Column | Evidence |
|---|---|---|---|
| ARCH-01 | Config Server with centralized `config-repo` | Done | `infrastructure/config-server`, `config-repo/*.yml` |
| ARCH-02 | Eureka discovery server | Done | `infrastructure/discovery-server`, `http://localhost:8761` |
| ARCH-03 | API Gateway with explicit routes + fallback | Done | `config-repo/api-gateway.yml`, 9/9 gateway probes |
| ARCH-04 | Six autonomous business microservices | Done | `product/inventory/supplier/user/procurement/payment-service` |
| ARCH-05 | One independent MySQL DB per microservice | Done | `docker-compose.yml` MySQL services, per-service DB URLs |
| ARCH-06 | Synchronous communication with OpenFeign | Done | Feign clients + `RemoteCallExecutor` |
| RES-01 | Resilience4j Retry (3 attempts / 500 ms) | Done | `config-repo/*-service.yml` |
| RES-02 | Resilience4j Rate Limiter (5 req/s) | Done | `config-repo/*-service.yml` |
| RES-03 | Resilience4j Circuit Breaker | Done | `config-repo/*-service.yml` |
| RES-04 | Fallback methods and failure classification | Done | `RemoteCallExecutor`, caller fallbacks, `RESILIENCE4J-IMPLEMENTATION-REPORT.md` |
| RES-05 | Failure scenarios (service/DB/network/timeout) | Done | `scripts/scenarios.ps1`, `scripts/demo-console.ps1` |
| OBS-01 | Micrometer metrics + Prometheus | Done | `MONITORING-METRICS-REPORT.md`, `monitoring/prometheus/` |
| OBS-02 | Grafana provisioning + 4 dashboards | Done | `GRAFANA-MONITORING-REPORT.md`, `monitoring/grafana/` |
| OBS-03 | Zipkin tracing with Feign spans | Done | `ZIPKIN-TRACING-REPORT.md`, `monitoring/evidence/` |
| LB-01 | Two Product instances + Eureka registration | Done | `product-service-2`, `LOAD-BALANCING-REPORT.md` |
| LB-02 | Load-balancing + failover verification | Done | `LOAD-BALANCING-REPORT.md`, `load-balancing-evidence/` |
| CQRS-01 | Axon commands/events/aggregate in one module | Done | `procurement-service/.../cqrs/` |
| CQRS-02 | Projector + `@QueryHandler` + MySQL read model | Done | `InvoiceProjector`, `InvoiceQueryHandler`, Flyway migrations |
| CQRS-03 | Axon Server in Docker | Done (config) | `docker-compose.yml` + `AXON_SERVER_*` env |
| DOC-01 | Swagger/OpenAPI on all services + gateway | Done | `SPRINGDOC-API-DOCUMENTATION.md` |
| DOC-02 | Postman collection (manual + automated) | Done | `postman/` |
| DOC-03 | Full README runbook | Done | `README.md` |
| TOOL-01 | Demo/test console for all scenarios | Done | `scripts/demo-console.ps1` |
| TOOL-02 | CLI scenario runner | Done | `scripts/run-scenarios.ps1` |
| TOOL-03 | Newman automated API tests | Done | `postman/Achat-Automated-Scenarios.*`, `scripts/run-newman.ps1` |
| CI-01 | GitHub Actions CI (build + tests) | Done | `.github/workflows/ci.yml` |
| CI-02 | GitHub Actions Docker image workflow | Done | `.github/workflows/docker-images.yml` |
| CI-03 | Manual demo smoke workflow | Done | `.github/workflows/demo-smoke.yml` |

## How to use the GitHub Projects board

1. Push this repository to GitHub.
2. Open the repository → **Projects** → **New project** → **Board**.
3. Create columns: `Backlog`, `To Do`, `In Progress`, `In Review`, `Done`.
4. Add the cards above as issues (or use the issue templates in `.github/ISSUE_TEMPLATE/`).
5. Optionally enable the built-in **Auto-add to project** workflow for new issues/PRs.

## Definition of Done

- Code/config implemented and committed.
- Tests or scenario evidence exists and is linked.
- Report/README updated.
- No secrets committed; `.env` remains untracked.
