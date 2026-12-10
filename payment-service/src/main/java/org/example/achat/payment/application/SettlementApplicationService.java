package org.example.achat.payment.application;

import org.example.achat.payment.api.dto.InvoiceEligibilityResponse;
import org.example.achat.payment.api.dto.InvoiceTotalResponse;
import org.example.achat.payment.api.dto.SettlementRequest;
import org.example.achat.payment.api.dto.SettlementResponse;
import org.example.achat.payment.domain.Settlement;
import org.example.achat.payment.infrastructure.client.InvoiceClient;
import org.example.achat.payment.infrastructure.persistence.SettlementRepository;
import org.example.achat.payment.infrastructure.resilience.RemoteCallExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

@Service
@Transactional
public class SettlementApplicationService {

    private final SettlementRepository repository;
    private final InvoiceClient invoiceClient;
    private final RemoteCallExecutor remoteCallExecutor;

    public SettlementApplicationService(
            SettlementRepository repository,
            InvoiceClient invoiceClient,
            RemoteCallExecutor remoteCallExecutor) {
        this.repository = repository;
        this.invoiceClient = invoiceClient;
        this.remoteCallExecutor = remoteCallExecutor;
    }

    @Transactional(readOnly = true)
    public List<SettlementResponse> findAll() {
        return repository.findAll().stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public SettlementResponse findById(Long id) {
        return toResponse(repository.findById(id).orElseThrow(() -> new SettlementNotFoundException(id)));
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public SettlementResponse create(SettlementRequest request) {
        validateInvoiceEligibility(request.factureId());
        Settlement settlement = new Settlement();
        apply(settlement, request);
        return toResponse(repository.save(settlement));
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public SettlementResponse update(Long id, SettlementRequest request) {
        Settlement settlement = repository.findById(id).orElseThrow(() -> new SettlementNotFoundException(id));
        validateInvoiceEligibility(request.factureId());
        apply(settlement, request);
        return toResponse(repository.save(settlement));
    }

    public void delete(Long id) {
        if (!repository.existsById(id)) {
            throw new SettlementNotFoundException(id);
        }
        repository.deleteById(id);
    }

    @Transactional(readOnly = true)
    public List<SettlementResponse> findByInvoice(Long invoiceId) {
        return repository.findByFactureId(invoiceId).stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public float getRevenue(LocalDate startDate, LocalDate endDate) {
        if (startDate.isAfter(endDate)) {
            throw new IllegalArgumentException("Start date must be before or equal to end date");
        }
        return repository.getRevenueBetweenDates(startDate, endDate);
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public float getRecoveryRate(LocalDate startDate, LocalDate endDate) {
        if (startDate.isAfter(endDate)) {
            throw new IllegalArgumentException("Start date must be before or equal to end date");
        }
        InvoiceTotalResponse invoiceTotal = getInvoiceTotal(startDate, endDate);
        float paymentTotal = repository.getRevenueBetweenDates(startDate, endDate);
        return (paymentTotal / invoiceTotal.total()) * 100;
    }

    private void validateInvoiceEligibility(Long invoiceId) {
        InvoiceEligibilityResponse eligibility = remoteCallExecutor.execute(
                "procurementService",
                () -> invoiceClient.getPaymentEligibility(invoiceId),
                failure -> eligibilityFallback(invoiceId, failure));
        if (eligibility == null
                || !invoiceId.equals(eligibility.invoiceId())
                || (!eligibility.eligible() && eligibility.reasonCode() == null)) {
            eligibilityFallback(
                    invoiceId, new IllegalStateException("Procurement returned an invalid eligibility response"));
        }
        if (!eligibility.eligible()) {
            throw new InvoiceNotEligibleException(eligibility.reasonCode());
        }
    }

    private InvoiceTotalResponse getInvoiceTotal(LocalDate startDate, LocalDate endDate) {
        InvoiceTotalResponse total = remoteCallExecutor.execute(
                "procurementService",
                () -> invoiceClient.getInvoiceTotal(startDate.toString(), endDate.toString()),
                failure -> invoiceTotalFallback(startDate, endDate, failure));
        if (total == null) {
            return invoiceTotalFallback(
                    startDate,
                    endDate,
                    new IllegalStateException("Procurement returned an empty invoice total"));
        }
        return total;
    }

    /**
     * Fail-closed fallback for the protected invoice eligibility lookup. A 404 is
     * a missing invoice, another 4xx is a downstream business rejection, and any
     * other terminal failure is Procurement unavailability. No eligible default
     * is substituted.
     */
    private InvoiceEligibilityResponse eligibilityFallback(Long invoiceId, Throwable failure) {
        if (failure instanceof feign.FeignException.NotFound) {
            throw new InvoiceNotFoundException(invoiceId);
        }
        if (isBusinessRejection(failure)) {
            throw new InvoiceReferenceRejectedException(invoiceId, failure);
        }
        throw new InvoiceServiceUnavailableException(failure);
    }

    /**
     * Fail-closed fallback for the protected invoice-total lookup used by the
     * legacy recovery-rate report. It never substitutes a fabricated zero.
     */
    private InvoiceTotalResponse invoiceTotalFallback(
            LocalDate startDate, LocalDate endDate, Throwable failure) {
        if (failure instanceof feign.FeignException.NotFound) {
            throw new InvoiceNotFoundException("Procurement invoice report was not found");
        }
        if (isBusinessRejection(failure)) {
            throw new InvoiceReferenceRejectedException(
                    "Procurement service rejected the invoice report request", failure);
        }
        throw new InvoiceServiceUnavailableException(failure);
    }

    private boolean isBusinessRejection(Throwable failure) {
        return failure instanceof feign.FeignException feign
                && feign.status() >= 400
                && feign.status() < 500;
    }

    private void apply(Settlement settlement, SettlementRequest request) {
        settlement.setMontantPaye(request.montantPaye());
        settlement.setMontantRestant(request.montantRestant());
        settlement.setPayee(request.payee());
        settlement.setDateReglement(request.dateReglement());
        settlement.setFactureId(request.factureId());
    }

    private SettlementResponse toResponse(Settlement settlement) {
        return new SettlementResponse(
                settlement.getIdReglement(),
                settlement.getMontantPaye(),
                settlement.getMontantRestant(),
                settlement.getPayee(),
                settlement.getDateReglement(),
                settlement.getFactureId());
    }
}
