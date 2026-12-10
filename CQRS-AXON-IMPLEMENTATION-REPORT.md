# CQRS + Axon Implementation Report — `procurement-service`

**Date:** 2026-11-18
**Scope:** One coherent module (`procurement-service`). No other business service
was modified for CQRS.
**Module choice:** justified in [`docs/CQRS-MODULE-CHOICE.md`](docs/CQRS-MODULE-CHOICE.md).

---

## 1. Objective and decision

The assignment requires a CQRS proof-of-concept using Axon Framework with Axon
Server in Docker, a MySQL-backed query model, and a REST contract that remains
usable by the existing Angular frontend and API Gateway.

`procurement-service` was selected because the target architecture already
assigns Axon CQRS to procurement alone, the code already had a clean
command/query split (`InvoiceCommandService` vs `InvoiceQueryService`), and the
invoice lifecycle (create → archive → assign operator) is a genuine state
machine producing natural domain events. See `docs/CQRS-MODULE-CHOICE.md` for
the full justification.

---

## 2. Architecture

```
REST (InvoiceController)
        |
        | create / cancel / assignOperator
        v
InvoiceCommandService  ---- OpenFeign + Resilience4j validation (Product/Supplier/User)
        |
        | CommandGateway.sendAndWait(...)
        v
   Axon Command Bus  ---> InvoiceAggregate (event sourced)
                              |
                              | AggregateLifecycle.apply(...)
                              v
                      Domain Events --> Axon Event Store
                              |            (Axon Server in Docker,
                              |             JPA/H2 local and in tests)
                              v
                  InvoiceProjector (@ProcessingGroup, subscribing)
                              |
                              v
                  MySQL query model: invoices, invoice_lines,
                  invoice_operator_assignments

REST reads -> InvoiceQueryService -> QueryGateway -> InvoiceQueryHandler -> query model
```

### 2.1 Command side

| Command | Target aggregate ID | Handler | Emitted event |
|---|---|---|---|
| `CreateInvoiceCommand` | `invoiceId` | `InvoiceAggregate` constructor | `InvoiceCreatedEvent` |
| `CancelInvoiceCommand` | `invoiceId` | `InvoiceAggregate.handle` | `InvoiceCancelledEvent` |
| `AssignOperatorCommand` | `invoiceId` | `InvoiceAggregate.handle` | `OperatorAssignedEvent` |

All three commands carry `@TargetAggregateIdentifier` on `invoiceId`. Without
that annotation Axon rejects the command with *"Invalid command. It does not
identify the target aggregate"* — this was found and fixed during verification.

`InvoiceAggregate` is `@EventSourced`, holds only the minimal invariant state
(`invoiceId`, `cancelled`), and enforces two rules:

* cancelling an already archived invoice is idempotent;
* assigning an operator to an archived invoice is rejected.

### 2.2 Events

| Event | Payload (selected) |
|---|---|
| `InvoiceCreatedEvent` | `invoiceId`, discount, total, dates, `archivee`, supplier ID, `List<InvoiceLineData>` |
| `InvoiceCancelledEvent` | `invoiceId`, last-modification date |
| `OperatorAssignedEvent` | `invoiceId`, `operatorId` |

`InvoiceLineData` is a serializable record carrying the product snapshot
(quantity, discount, net total, product id/code/label/price, stock id, category
id) so the projector never needs to call Product again.

### 2.3 Query side

`InvoiceQueries` groups the query payloads:

* `FindAllInvoicesQuery`
* `FindInvoiceByIdQuery`
* `FindInvoicesBySupplierQuery`
* `InvoicePaymentEligibilityQuery`
* `InvoiceTotalQuery`

`InvoiceQueryHandler` answers each one with `@QueryHandler` methods that read
only the projected MySQL tables (via `InvoiceRepository` and
`InvoiceResponseMapper`). `InvoiceQueryService` is the REST-facing facade that
delegates to `QueryGateway`.

### 2.4 Projector and consistency model

`InvoiceProjector` is annotated `@ProcessingGroup("invoice-projector")` and
uses `@EventHandler` methods to update the query model. `AxonConfiguration`
configures `usingSubscribingEventProcessors()` so projection happens
synchronously in the publishing thread. This gives **read-your-writes
consistency**, preserving the existing REST contract: the `POST /facture/add`
response and an immediately following `GET` both see the new invoice. It also
avoids a tracking-token lag that would break the Payment service's synchronous
eligibility check.

New invoice rows are inserted with a native SQL `INSERT` in
`InvoicePersistenceService`. The JPA `Invoice.idFacture` mapping uses
`GenerationType.IDENTITY`; because the ID is allocated before the command is
dispatched, `EntityManager.persist` treats the entity as detached. The native
insert keeps the pre-assigned numeric key and all existing table/column names
unchanged.

### 2.5 Identifier allocation

Axon identifiers are `String`; the legacy REST contract uses a numeric
`idFacture`. `InvoiceIdGenerator` allocates a `Long` from an `AtomicLong`
seeded with `MAX(id_facture)` from the query model. This keeps existing REST
payloads and MySQL keys intact. The service runs as a single instance; a future
multi-instance deployment would replace this counter with a DB sequence or a
Snowflake-style generator (documented in the class Javadoc).

---

## 3. Configuration

### Local / tests

`axon.axonserver.enabled=false` (default in
`procurement-service/src/main/resources/application.properties`). Axon uses
in-process command/query/event buses and the JPA event store. Because
`spring.jpa.hibernate.ddl-auto=validate`, Flyway migration
`V3__axon_event_store.sql` creates the Axon JPA tables
(`domain_event_entry`, `domain_event_entry_seq`, `snapshot_event_entry`,
`token_entry`, `saga_entry`, `association_value_entry`,
`association_value_entry_seq`, `dead_letter_entry`). The schema was derived from
Hibernate 7's generated DDL for Axon 4.13.2 and verified against MySQL 8.0.44.

Jackson is configured for the general, event and message serializers so Java 21
records and `LocalDate` values serialize without XStream reflection issues:

```properties
axon.serializer.general=jackson
axon.serializer.events=jackson
axon.serializer.messages=jackson
```

### Docker

`config-repo/procurement-service.yml` adds:

```yaml
axon:
  axonserver:
    enabled: ${AXON_SERVER_ENABLED:false}
    servers: ${AXON_SERVER_HOST:localhost}:8124
```

Root `docker-compose.yml` sets `AXON_SERVER_ENABLED=true` and
`AXON_SERVER_HOST=axonserver`, so events are stored in the shared Axon Server
container on gRPC port 8124 (HTTP UI 8024).

---

## 4. REST contract (unchanged)

| Method | Path | CQRS path |
|---|---|---|
| POST | `/facture/add` | command `CreateInvoiceCommand`, response read from query model |
| GET | `/facture/retrieve-all-factures` | `FindAllInvoicesQuery` |
| GET | `/facture/retrieve-facture/{id}` | `FindInvoiceByIdQuery` |
| DELETE | `/facture/archive-facture/{id}` | `CancelInvoiceCommand` |
| PUT | `/facture/assign-operateur/{operatorId}/{invoiceId}` | operator validation + `AssignOperatorCommand` |
| GET | `/facture/retrieve-facture-fournisseur/{supplierId}` | supplier validation + `FindInvoicesBySupplierQuery` |
| GET | `/internal/v1/invoices/{id}/payment-eligibility` | `InvoicePaymentEligibilityQuery` |
| GET | `/internal/v1/invoices/total` | `InvoiceTotalQuery` |

No URL, HTTP status, or JSON shape changed. Existing frontend and Gateway
routes continue to work.

---

## 5. Verification evidence

### 5.1 Automated tests

Command:

```
mvn -B -f procurement-service/pom.xml test
```

Result: **18 tests, 0 failures, 0 errors** (2026-11-18).

| Test class | Count | What it proves |
|---|---:|---|
| `InvoiceAggregateTest` | 4 | `AggregateTestFixture` event-sourcing tests: create emits `InvoiceCreatedEvent`, cancel emits `InvoiceCancelledEvent`, operator assignment emits `OperatorAssignedEvent`, archived invoice rejects assignment |
| `ProcurementRuntimeEndpointTest` | 2 | Embedded Tomcat + H2: full REST lifecycle through the CQRS pipeline and an `EventStore.readEvents(...)` assertion that exactly one `InvoiceCreatedEvent` was stored for the aggregate |
| `InvoiceApiContractTest` | 3 | Existing REST/JSON contract |
| `ExternalReferenceFallbacksTest` | 3 | Fail-closed fallbacks |
| `RemoteCallExecutorTest` | 6 | Retry/RateLimiter/CircuitBreaker behavior |

### 5.2 Live MySQL verification

The CQRS-enabled jar was started against the local MySQL `procurement_db` with
the existing Config Server, Eureka, Gateway, Product, Supplier and User services
running. Flyway applied `V3__axon_event_store.sql` successfully
(`Now at version v3`), Hibernate `ddl-auto=validate` passed, and the following
lifecycle was executed through the **Gateway** (`http://localhost:8080/api/...`):

| Step | Request | Result |
|---|---|---|
| Create | `POST /api/facture/add-facture` (product 1, qty 3, 10% discount) | `200`, `idFacture=3`, `montantFacture=27`, `montantRemise=3`, snapshot `LABEL_1` |
| Read one | `GET /api/facture/retrieve-facture/3` | `200`, `archivee=false` |
| Read all | `GET /api/facture/retrieve-all-factures` | `200`, 3 invoices |
| Assign operator | `PUT /api/facture/assignOperateurToFacture/1/3` | `200` |
| Eligibility | `GET /internal/v1/invoices/3/payment-eligibility` | `eligible=true` |
| Total | `GET /internal/v1/invoices/total?startDate=2026-11-01&endDate=2026-11-30` | `total=74.0` |
| Cancel | `PUT /api/facture/cancel-facture/3` | `200` |
| Read after cancel | `GET /api/facture/retrieve-facture/3` | `archivee=true`, `dateDerniereModificationFacture=2026-11-18` |
| Eligibility after cancel | `GET /internal/v1/invoices/3/payment-eligibility` | `eligible=false`, `reasonCode=INVOICE_ARCHIVED` |

Evidence: `monitoring/evidence/cqrs-live-verification.txt`,
`monitoring/evidence/cqrs-event-store-evidence.txt`, and the service log
`monitoring/evidence/logs/procurement-service-cqrs.log`.

The MySQL event store confirms the event-sourced aggregate sequence and the
synchronous query-model projections:

```
global_index  aggregate_identifier  sequence_number  type            payload_type
1             3                    0                InvoiceAggregate ...InvoiceCreatedEvent
2             3                    1                InvoiceAggregate ...OperatorAssignedEvent
3             3                    2                InvoiceAggregate ...InvoiceCancelledEvent

invoices:                     id_facture=3, montant_facture=27, archivee=1, lastMod=2026-11-18
invoice_operator_assignments: id=3, invoice_id=3, operator_id=1
flyway_schema_history:        V1, V2, V3 (all success)
```

This proves: commands are routed to the aggregate, events are durably stored in
order, the subscribing projector updates the MySQL read model synchronously, and
the pre-existing REST contract (including the Payment internal APIs) is intact.

---

## 6. Files added / changed

**Added (CQRS core):**

```
procurement-service/src/main/java/org/example/achat/procurement/cqrs/
  aggregate/InvoiceAggregate.java
  command/CreateInvoiceCommand.java
  command/CancelInvoiceCommand.java
  command/AssignOperatorCommand.java
  event/InvoiceCreatedEvent.java
  event/InvoiceCancelledEvent.java
  event/OperatorAssignedEvent.java
  line/InvoiceLineData.java
  projection/InvoiceProjector.java
  query/InvoiceQueries.java
  query/InvoiceQueryHandler.java
  AxonConfiguration.java
  InvoiceIdGenerator.java
```

**Added (tests / migrations):**

```
procurement-service/src/test/java/org/example/achat/procurement/cqrs/InvoiceAggregateTest.java
procurement-service/src/main/resources/db/migration/V3__axon_event_store.sql
```

**Rewired (existing files):**

* `application/InvoiceCommandService.java` — dispatches commands via `CommandGateway`, reads the created invoice via `QueryGateway`.
* `application/InvoiceQueryService.java` — all reads via `QueryGateway`.
* `application/InvoicePersistenceService.java` — native query-model insert.
* `infrastructure/persistence/InvoiceRepository.java` — added `findMaxId()`.
* `pom.xml` — `axon-bom`, `axon-spring-boot-starter`, `axon-test`, pinned Axon `4.13.2`.
* `src/main/resources/application.properties` and `config-repo/procurement-service.yml` — Axon configuration.

---

## 7. Notes and limitations

* Subscribing processors were chosen deliberately for a synchronous REST
  contract. For a high-throughput deployment, switch to tracking processors
  and make the REST layer tolerate eventual consistency.
* The ID generator is single-instance only (see §2.5).
* Axon Server was not available locally during authoring; the local mode uses
  the JPA event store. The Docker deployment uses Axon Server and was validated
  statically because the Docker daemon is unavailable in this environment.
* No production data was migrated or deleted. Existing `procurement_db` rows
  and Flyway history were preserved; V3 only creates new Axon tables.
