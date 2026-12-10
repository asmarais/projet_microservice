# CQRS / Axon proof-of-concept — module choice

## Decision: `procurement-service`

The CQRS+Axon proof is implemented **inside `procurement-service` only**. No other business
service is modified for CQRS.

## Justification

1. **The target architecture already assigns Axon CQRS to procurement and only procurement.**
   `docs/migration/02-revised-target-architecture.md` §2.5 states that procurement uses Axon
   Framework for CQRS, that the model must stay contained within this service, and that the event
   store must be procurement-owned (or a dedicated Axon Server) — never a shared business database.
   `docs/migration/07-microservices-development-standards.md` repeats that Axon CQRS is specified
   for procurement only.

2. **The code is already split along command/query lines.** `InvoiceCommandService` owns all
   writes (create, cancel, assign operator) and `InvoiceQueryService` owns all reads (findAll,
   findById, findBySupplier, payment eligibility, totals). This is the natural seam for introducing
   `CommandGateway`/`QueryGateway`, commands, events, an aggregate, and a projector without
   inventing an artificial domain.

3. **The invoice lifecycle is a real state machine, not CRUD.** An invoice is created with
   priced lines and a product snapshot, can be cancelled (`archivee = true`), and can have an
   operator assigned. These are natural commands producing natural domain events
   (`InvoiceCreatedEvent`, `InvoiceCancelledEvent`, `OperatorAssignedEvent`).

4. **External validation creates a clean command/query boundary.** Supplier, Product and Operator
   references are validated synchronously with OpenFeign + Resilience4j before a command is
   dispatched. The existing fail-closed fallbacks and HTTP status mapping (404/422/503) stay in
   the application service, so the REST contract does not change.

5. **Other modules are poor fits.** `product`, `inventory`, `supplier` and `user` are simple CRUD
   master-data services; `payment` has a Feign dependency on procurement but adding a second CQRS
   model would exceed the "one coherent module" requirement.

## Scope boundary

* CQRS types live under `org.example.achat.procurement.cqrs`.
* The existing write/read JPA tables (`invoices`, `invoice_lines`, `invoice_operator_assignments`)
  become the **query-model projections**, updated by `@EventHandler` methods.
* Axon Server is the event store and command/query routing backbone in the Docker
  deployment (Docker service, gRPC port 8124, HTTP UI 8024).
* Local and test runs use the embedded JPA event store instead (`AXON_SERVER_ENABLED=false`),
  with the Flyway-created `domain_event_entry` tables; no external Axon Server is required
  to run the service or the tests.
* Cross-service calls remain OpenFeign; CQRS/Axon does **not** imply cross-service ACID.
