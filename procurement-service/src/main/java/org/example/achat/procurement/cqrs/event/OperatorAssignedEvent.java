package org.example.achat.procurement.cqrs.event;

import java.io.Serializable;

/** Domain event emitted after an operator has been validated and assigned to an invoice. */
public record OperatorAssignedEvent(
        Long invoiceId,
        Long operatorId) implements Serializable {
}
