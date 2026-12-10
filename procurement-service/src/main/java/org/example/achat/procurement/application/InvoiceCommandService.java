package org.example.achat.procurement.application;

import org.axonframework.commandhandling.gateway.CommandGateway;
import org.axonframework.queryhandling.QueryGateway;
import org.example.achat.procurement.api.dto.InvoiceLineRequest;
import org.example.achat.procurement.api.dto.InvoiceRequest;
import org.example.achat.procurement.api.dto.InvoiceResponse;
import org.example.achat.procurement.api.dto.ProductResponse;
import org.example.achat.procurement.cqrs.InvoiceIdGenerator;
import org.example.achat.procurement.cqrs.command.AssignOperatorCommand;
import org.example.achat.procurement.cqrs.command.CancelInvoiceCommand;
import org.example.achat.procurement.cqrs.command.CreateInvoiceCommand;
import org.example.achat.procurement.cqrs.line.InvoiceLineData;
import org.example.achat.procurement.cqrs.query.InvoiceQueries.FindInvoiceByIdQuery;
import org.example.achat.procurement.cqrs.query.InvoiceQueries.InvoiceLookupResult;
import org.example.achat.procurement.infrastructure.client.OperatorClient;
import org.example.achat.procurement.infrastructure.client.ProductClient;
import org.example.achat.procurement.infrastructure.client.SupplierClient;
import org.example.achat.procurement.infrastructure.persistence.InvoiceRepository;
import org.example.achat.procurement.infrastructure.resilience.RemoteCallExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Command-side application service. External references are still validated synchronously with
 * OpenFeign + Resilience4j; once validation succeeds the state change is expressed as an Axon
 * command and the REST response is read back from the projected query model.
 */
@Service
@Transactional
public class InvoiceCommandService {

    private final InvoiceRepository repository;
    private final SupplierClient supplierClient;
    private final OperatorClient operatorClient;
    private final ProductClient productClient;
    private final RemoteCallExecutor remoteCallExecutor;
    private final CommandGateway commandGateway;
    private final QueryGateway queryGateway;
    private final InvoiceIdGenerator idGenerator;

    public InvoiceCommandService(
            InvoiceRepository repository,
            SupplierClient supplierClient,
            OperatorClient operatorClient,
            ProductClient productClient,
            RemoteCallExecutor remoteCallExecutor,
            CommandGateway commandGateway,
            QueryGateway queryGateway,
            InvoiceIdGenerator idGenerator) {
        this.repository = repository;
        this.supplierClient = supplierClient;
        this.operatorClient = operatorClient;
        this.productClient = productClient;
        this.remoteCallExecutor = remoteCallExecutor;
        this.commandGateway = commandGateway;
        this.queryGateway = queryGateway;
        this.idGenerator = idGenerator;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public InvoiceResponse create(InvoiceRequest request) {
        if (request.fournisseurId() != null) {
            remoteCallExecutor.execute(
                    "supplierService",
                    () -> supplierClient.findSupplier(request.fournisseurId()),
                    failure -> ExternalReferenceFallbacks.referenceFallback(
                            "supplier", "Fournisseur", request.fournisseurId(), failure));
        }

        List<InvoiceLineData> lines = new ArrayList<>();
        float invoiceTotal = 0;
        float invoiceDiscount = 0;
        if (request.detailsFacture() != null) {
            for (InvoiceLineRequest lineRequest : request.detailsFacture()) {
                ProductResponse product = findProduct(lineRequest.produit().idProduit());
                float grossTotal = lineRequest.qteCommandee() * product.prix();
                float discount = (grossTotal * lineRequest.pourcentageRemise()) / 100;
                float netTotal = grossTotal - discount;

                lines.add(new InvoiceLineData(
                        lineRequest.qteCommandee(),
                        lineRequest.pourcentageRemise(),
                        discount,
                        netTotal,
                        product.idProduit(),
                        product.codeProduit(),
                        product.libelleProduit(),
                        product.prix(),
                        product.stockId(),
                        product.categorieProduitId()));

                invoiceTotal += netTotal;
                invoiceDiscount += discount;
            }
        }
        if (!lines.isEmpty()) {
            invoiceTotal = lines.stream().reduce(0f, (t, l) -> t + l.prixTotalDetail(), Float::sum);
            invoiceDiscount = lines.stream().reduce(0f, (t, l) -> t + l.montantRemise(), Float::sum);
        }

        Long invoiceId = idGenerator.nextId();
        commandGateway.sendAndWait(new CreateInvoiceCommand(
                invoiceId,
                lines.isEmpty() ? request.montantRemise() : invoiceDiscount,
                lines.isEmpty() ? request.montantFacture() : invoiceTotal,
                request.dateCreationFacture(),
                request.dateDerniereModificationFacture(),
                request.archivee(),
                request.fournisseurId(),
                lines));

        // Subscribing projector has already updated the query model when sendAndWait returns.
        CompletableFuture<InvoiceLookupResult> response = queryGateway.query(
                new FindInvoiceByIdQuery(invoiceId),
                org.axonframework.messaging.responsetypes.ResponseTypes.instanceOf(
                        InvoiceLookupResult.class));
        return response.join().invoice();
    }

    public void cancel(Long id) {
        // Preserve the legacy no-op behaviour for unknown invoices.
        if (!repository.existsById(id)) {
            return;
        }
        commandGateway.sendAndWait(new CancelInvoiceCommand(id));
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void assignOperator(Long operatorId, Long invoiceId) {
        if (!repository.existsById(invoiceId)) {
            throw new InvoiceNotFoundException(invoiceId);
        }
        remoteCallExecutor.execute(
                "userService",
                () -> operatorClient.findOperator(operatorId),
                failure -> ExternalReferenceFallbacks.referenceFallback(
                        "user", "Operateur", operatorId, failure));
        commandGateway.sendAndWait(new AssignOperatorCommand(invoiceId, operatorId));
    }

    private ProductResponse findProduct(Long productId) {
        ProductResponse product = remoteCallExecutor.execute(
                "productService",
                () -> productClient.findProduct(productId),
                failure -> ExternalReferenceFallbacks.referenceFallback(
                        "product", "Produit", productId, failure));
        if (product == null
                || product.idProduit() == null
                || !productId.equals(product.idProduit())
                || product.prix() == null) {
            return ExternalReferenceFallbacks.referenceFallback(
                    "product",
                    "Produit",
                    productId,
                    new IllegalStateException("Product Service returned an invalid response"));
        }
        return product;
    }
}
