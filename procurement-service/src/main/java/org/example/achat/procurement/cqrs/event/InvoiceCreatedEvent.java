package org.example.achat.procurement.cqrs.event;

import org.example.achat.procurement.cqrs.line.InvoiceLineData;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.List;

/** Domain event emitted when an invoice is created. The priced lines are part of the event. */
public record InvoiceCreatedEvent(
        Long invoiceId,
        float montantRemise,
        float montantFacture,
        LocalDate dateCreationFacture,
        LocalDate dateDerniereModificationFacture,
        Boolean archivee,
        Long fournisseurId,
        List<InvoiceLineData> detailsFacture) implements Serializable {
}
