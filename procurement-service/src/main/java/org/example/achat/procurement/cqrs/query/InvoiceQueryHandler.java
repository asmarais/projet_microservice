package org.example.achat.procurement.cqrs.query;

import org.axonframework.queryhandling.QueryHandler;
import org.example.achat.procurement.api.dto.InvoicePaymentEligibilityResponse;
import org.example.achat.procurement.api.dto.InvoiceResponse;
import org.example.achat.procurement.api.dto.InvoiceTotalResponse;
import org.example.achat.procurement.application.InvoiceNotFoundException;
import org.example.achat.procurement.application.InvoiceResponseMapper;
import org.example.achat.procurement.cqrs.query.InvoiceQueries.FindAllInvoicesQuery;
import org.example.achat.procurement.cqrs.query.InvoiceQueries.FindInvoiceByIdQuery;
import org.example.achat.procurement.cqrs.query.InvoiceQueries.FindInvoicesBySupplierQuery;
import org.example.achat.procurement.cqrs.query.InvoiceQueries.InvoiceLookupResult;
import org.example.achat.procurement.cqrs.query.InvoiceQueries.InvoicePaymentEligibilityQuery;
import org.example.achat.procurement.cqrs.query.InvoiceQueries.InvoiceTotalQuery;
import org.example.achat.procurement.domain.Invoice;
import org.example.achat.procurement.infrastructure.persistence.InvoiceRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Read side: all invoice queries are answered from the projected MySQL tables. */
@Component
@Transactional(readOnly = true)
public class InvoiceQueryHandler {

    private final InvoiceRepository repository;
    private final InvoiceResponseMapper mapper;

    public InvoiceQueryHandler(InvoiceRepository repository, InvoiceResponseMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @QueryHandler
    public List<InvoiceResponse> handle(FindAllInvoicesQuery query) {
        return repository.findAll().stream().map(mapper::toResponse).toList();
    }

    @QueryHandler
    public InvoiceLookupResult handle(FindInvoiceByIdQuery query) {
        return new InvoiceLookupResult(repository.findById(query.invoiceId())
                .map(mapper::toResponse)
                .orElse(null));
    }

    @QueryHandler
    public List<InvoiceResponse> handle(FindInvoicesBySupplierQuery query) {
        return repository.findByFournisseurId(query.supplierId()).stream()
                .map(mapper::toResponse)
                .toList();
    }

    @QueryHandler
    public InvoicePaymentEligibilityResponse handle(InvoicePaymentEligibilityQuery query) {
        Invoice invoice = repository.findById(query.invoiceId())
                .orElseThrow(() -> new InvoiceNotFoundException(query.invoiceId()));
        boolean eligible = !Boolean.TRUE.equals(invoice.getArchivee());
        return new InvoicePaymentEligibilityResponse(
                query.invoiceId(), eligible, eligible ? null : "INVOICE_ARCHIVED");
    }

    @QueryHandler
    public InvoiceTotalResponse handle(InvoiceTotalQuery query) {
        if (query.startDate().isAfter(query.endDate())) {
            throw new IllegalArgumentException("Start date must be before or equal to end date");
        }
        float total = (float) repository
                .findByDateCreationFactureBetweenAndArchiveeFalse(query.startDate(), query.endDate())
                .stream()
                .mapToDouble(Invoice::getMontantFacture)
                .sum();
        return new InvoiceTotalResponse(total);
    }
}
