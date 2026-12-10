package org.example.achat.procurement.application;

import org.axonframework.messaging.responsetypes.ResponseTypes;
import org.axonframework.queryhandling.QueryGateway;
import org.example.achat.procurement.api.dto.InvoicePaymentEligibilityResponse;
import org.example.achat.procurement.api.dto.InvoiceResponse;
import org.example.achat.procurement.api.dto.InvoiceTotalResponse;
import org.example.achat.procurement.cqrs.query.InvoiceQueries.FindAllInvoicesQuery;
import org.example.achat.procurement.cqrs.query.InvoiceQueries.FindInvoiceByIdQuery;
import org.example.achat.procurement.cqrs.query.InvoiceQueries.FindInvoicesBySupplierQuery;
import org.example.achat.procurement.cqrs.query.InvoiceQueries.InvoiceLookupResult;
import org.example.achat.procurement.cqrs.query.InvoiceQueries.InvoicePaymentEligibilityQuery;
import org.example.achat.procurement.cqrs.query.InvoiceQueries.InvoiceTotalQuery;
import org.example.achat.procurement.infrastructure.client.SupplierClient;
import org.example.achat.procurement.infrastructure.resilience.RemoteCallExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/** Query-side facade: delegates every read to an Axon {@code @QueryHandler}. */
@Service
@Transactional(readOnly = true)
public class InvoiceQueryService {

    private final QueryGateway queryGateway;
    private final SupplierClient supplierClient;
    private final RemoteCallExecutor remoteCallExecutor;

    public InvoiceQueryService(
            QueryGateway queryGateway,
            SupplierClient supplierClient,
            RemoteCallExecutor remoteCallExecutor) {
        this.queryGateway = queryGateway;
        this.supplierClient = supplierClient;
        this.remoteCallExecutor = remoteCallExecutor;
    }

    public List<InvoiceResponse> findAll() {
        return queryGateway.query(new FindAllInvoicesQuery(),
                ResponseTypes.multipleInstancesOf(InvoiceResponse.class)).join();
    }

    public InvoiceResponse findById(Long id) {
        return queryGateway.query(new FindInvoiceByIdQuery(id),
                ResponseTypes.instanceOf(InvoiceLookupResult.class)).join().invoice();
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public List<InvoiceResponse> findBySupplier(Long supplierId) {
        remoteCallExecutor.execute(
                "supplierService",
                () -> supplierClient.findSupplier(supplierId),
                failure -> ExternalReferenceFallbacks.referenceFallback(
                        "supplier", "Fournisseur", supplierId, failure));
        return queryGateway.query(new FindInvoicesBySupplierQuery(supplierId),
                ResponseTypes.multipleInstancesOf(InvoiceResponse.class)).join();
    }

    public InvoicePaymentEligibilityResponse paymentEligibility(Long invoiceId) {
        return queryGateway.query(new InvoicePaymentEligibilityQuery(invoiceId),
                ResponseTypes.instanceOf(InvoicePaymentEligibilityResponse.class)).join();
    }

    public InvoiceTotalResponse totalForPaymentReporting(LocalDate startDate, LocalDate endDate) {
        return queryGateway.query(new InvoiceTotalQuery(startDate, endDate),
                ResponseTypes.instanceOf(InvoiceTotalResponse.class)).join();
    }
}
