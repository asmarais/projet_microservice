package org.example.achat.procurement.cqrs.command;

import org.axonframework.modelling.command.TargetAggregateIdentifier;

import java.io.Serializable;

/** Command that assigns an operator (validated via User Service) to an invoice. */
public record AssignOperatorCommand(
        @TargetAggregateIdentifier Long invoiceId,
        Long operatorId) implements Serializable {
}
