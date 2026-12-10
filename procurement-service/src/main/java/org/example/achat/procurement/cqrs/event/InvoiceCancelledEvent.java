package org.example.achat.procurement.cqrs.event;

import java.io.Serializable;
import java.time.LocalDate;

/** Domain event emitted when an invoice is archived (legacy "cancel" operation). */
public record InvoiceCancelledEvent(
        Long invoiceId,
        LocalDate dateDerniereModificationFacture) implements Serializable {
}
