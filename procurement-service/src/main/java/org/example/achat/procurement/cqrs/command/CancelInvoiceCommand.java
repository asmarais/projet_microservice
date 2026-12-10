package org.example.achat.procurement.cqrs.command;

import org.axonframework.modelling.command.TargetAggregateIdentifier;

import java.io.Serializable;

/** Command that archives an existing invoice (legacy "cancel" semantics). */
public record CancelInvoiceCommand(
        @TargetAggregateIdentifier Long invoiceId) implements Serializable {
}
