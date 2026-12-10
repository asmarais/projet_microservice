package org.example.achat.payment.infrastructure.client;

import org.example.achat.payment.api.dto.InvoiceEligibilityResponse;
import org.example.achat.payment.api.dto.InvoiceTotalResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "procurement-service")
public interface InvoiceClient {

    @GetMapping("/internal/v1/invoices/{invoiceId}/payment-eligibility")
    InvoiceEligibilityResponse getPaymentEligibility(@PathVariable("invoiceId") Long invoiceId);

    /**
     * Dates are passed as pre-formatted ISO strings. Feign's default query-map
     * encoder serialises LocalDate using Jackson's array form, which the
     * {@code @DateTimeFormat(iso = ISO.DATE)} controller parameter rejects with 400.
     */
    @GetMapping("/internal/v1/invoices/total")
    InvoiceTotalResponse getInvoiceTotal(
            @RequestParam("startDate") String startDate,
            @RequestParam("endDate") String endDate);
}
