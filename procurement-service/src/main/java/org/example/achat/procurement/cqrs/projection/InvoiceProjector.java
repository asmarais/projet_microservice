package org.example.achat.procurement.cqrs.projection;

import org.axonframework.config.ProcessingGroup;
import org.axonframework.eventhandling.EventHandler;
import org.example.achat.procurement.application.InvoicePersistenceService;
import org.example.achat.procurement.cqrs.event.InvoiceCancelledEvent;
import org.example.achat.procurement.cqrs.event.InvoiceCreatedEvent;
import org.example.achat.procurement.cqrs.event.OperatorAssignedEvent;
import org.example.achat.procurement.cqrs.line.InvoiceLineData;
import org.example.achat.procurement.domain.Invoice;
import org.example.achat.procurement.domain.InvoiceLine;
import org.example.achat.procurement.domain.InvoiceOperatorAssignment;
import org.example.achat.procurement.infrastructure.persistence.InvoiceOperatorAssignmentRepository;
import org.example.achat.procurement.infrastructure.persistence.InvoiceRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * Subscribing projector: updates the MySQL query model synchronously with event publication,
 * giving read-your-writes consistency for the existing REST contract.
 */
@Component
@ProcessingGroup("invoice-projector")
public class InvoiceProjector {

    private final InvoiceRepository invoices;
    private final InvoiceOperatorAssignmentRepository assignments;
    private final InvoicePersistenceService persistence;

    public InvoiceProjector(InvoiceRepository invoices,
                            InvoiceOperatorAssignmentRepository assignments,
                            InvoicePersistenceService persistence) {
        this.invoices = invoices;
        this.assignments = assignments;
        this.persistence = persistence;
    }

    @EventHandler
    @Transactional
    public void on(InvoiceCreatedEvent event) {
        Invoice invoice = new Invoice();
        invoice.setIdFacture(event.invoiceId());
        invoice.setMontantRemise(event.montantRemise());
        invoice.setMontantFacture(event.montantFacture());
        invoice.setDateCreationFacture(event.dateCreationFacture());
        invoice.setDateDerniereModificationFacture(event.dateDerniereModificationFacture());
        invoice.setArchivee(event.archivee());
        invoice.setFournisseurId(event.fournisseurId());

        List<InvoiceLine> lines = new ArrayList<>();
        for (InvoiceLineData data : event.detailsFacture()) {
            InvoiceLine line = new InvoiceLine();
            line.setQteCommandee(data.qteCommandee());
            line.setPourcentageRemise(data.pourcentageRemise());
            line.setMontantRemise(data.montantRemise());
            line.setPrixTotalDetail(data.prixTotalDetail());
            line.setProductId(data.productId());
            line.setProductCode(data.productCode());
            line.setProductLabel(data.productLabel());
            line.setProductPrice(data.productPrice());
            line.setProductStockId(data.productStockId());
            line.setProductCategoryId(data.productCategoryId());
            lines.add(line);
        }
        persistence.save(invoice, lines);
        // Nothing else to apply: the native insert writes the query-model rows.
    }

    @EventHandler
    @Transactional
    public void on(InvoiceCancelledEvent event) {
        invoices.findById(event.invoiceId()).ifPresent(invoice -> {
            invoice.setArchivee(true);
            invoice.setDateDerniereModificationFacture(event.dateDerniereModificationFacture());
            invoices.save(invoice);
        });
    }

    @EventHandler
    @Transactional
    public void on(OperatorAssignedEvent event) {
        Invoice invoice = invoices.getReferenceById(event.invoiceId());
        InvoiceOperatorAssignment assignment = new InvoiceOperatorAssignment();
        assignment.setInvoice(invoice);
        assignment.setOperatorId(event.operatorId());
        assignments.save(assignment);
    }
}
