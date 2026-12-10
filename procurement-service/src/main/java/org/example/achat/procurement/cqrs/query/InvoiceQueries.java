package org.example.achat.procurement.cqrs.query;

import org.example.achat.procurement.api.dto.InvoiceResponse;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.List;

/**
 * Query messages for the invoice read model. Grouping them in one final class keeps
 * the command/query type catalogue easy to scan while each nested record remains a
 * distinct Axon query payload.
 */
public final class InvoiceQueries {

    private InvoiceQueries() {
    }

    public record FindAllInvoicesQuery() implements Serializable {
    }

    public record FindInvoiceByIdQuery(Long invoiceId) implements Serializable {
    }

    public record FindInvoicesBySupplierQuery(Long supplierId) implements Serializable {
    }

    /** Wrapper allows a null payload without Axon treating the query as failed. */
    public record InvoiceLookupResult(InvoiceResponse invoice) implements Serializable {
    }

    public record InvoicePaymentEligibilityQuery(Long invoiceId) implements Serializable {
    }

    public record InvoiceTotalQuery(LocalDate startDate, LocalDate endDate) implements Serializable {
    }

    /** Convenience alias used by the write side to read back a freshly projected invoice. */
    public static List<InvoiceResponse> emptyResult() {
        return List.of();
    }
}
