package org.example.achat.procurement.cqrs.aggregate;

import org.axonframework.commandhandling.CommandHandler;
import org.axonframework.eventsourcing.EventSourcingHandler;
import org.axonframework.modelling.command.AggregateIdentifier;
import org.axonframework.modelling.command.AggregateLifecycle;
import org.axonframework.spring.stereotype.Aggregate;
import org.example.achat.procurement.cqrs.command.AssignOperatorCommand;
import org.example.achat.procurement.cqrs.command.CancelInvoiceCommand;
import org.example.achat.procurement.cqrs.command.CreateInvoiceCommand;
import org.example.achat.procurement.cqrs.event.InvoiceCancelledEvent;
import org.example.achat.procurement.cqrs.event.InvoiceCreatedEvent;
import org.example.achat.procurement.cqrs.event.OperatorAssignedEvent;

import java.time.LocalDate;

/**
 * Event-sourced aggregate for the invoice lifecycle. The aggregate holds no read-model
 * state: it only enforces command invariants and produces events that the projector
 * applies to the MySQL query tables.
 */
@Aggregate
public class InvoiceAggregate {

    @AggregateIdentifier
    private Long invoiceId;

    private boolean cancelled;

    /** Required no-arg constructor for Axon's event-sourcing repository. */
    protected InvoiceAggregate() {
    }

    @CommandHandler
    public InvoiceAggregate(CreateInvoiceCommand command) {
        AggregateLifecycle.apply(new InvoiceCreatedEvent(
                command.invoiceId(),
                command.montantRemise(),
                command.montantFacture(),
                command.dateCreationFacture(),
                command.dateDerniereModificationFacture(),
                command.archivee(),
                command.fournisseurId(),
                command.detailsFacture()));
    }

    @CommandHandler
    public void handle(CancelInvoiceCommand command) {
        if (cancelled) {
            return; // idempotent
        }
        AggregateLifecycle.apply(new InvoiceCancelledEvent(
                command.invoiceId(), LocalDate.now()));
    }

    @CommandHandler
    public void handle(AssignOperatorCommand command) {
        if (cancelled) {
            throw new IllegalStateException("Cannot assign an operator to an archived invoice");
        }
        AggregateLifecycle.apply(new OperatorAssignedEvent(
                command.invoiceId(), command.operatorId()));
    }

    @EventSourcingHandler
    public void on(InvoiceCreatedEvent event) {
        this.invoiceId = event.invoiceId();
        this.cancelled = Boolean.TRUE.equals(event.archivee());
    }

    @EventSourcingHandler
    public void on(InvoiceCancelledEvent event) {
        this.cancelled = true;
    }

    @EventSourcingHandler
    public void on(OperatorAssignedEvent event) {
        // Operator assignment is a pure read-model projection; no aggregate state changes.
    }
}
