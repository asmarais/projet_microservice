package org.example.achat.payment.application;

/**
 * A downstream business rejection of an invoice reference or invoice report
 * request. It is distinct from Procurement being unavailable and is never retried.
 */
public class InvoiceReferenceRejectedException extends RuntimeException {

    public InvoiceReferenceRejectedException(Long invoiceId, Throwable cause) {
        super("Procurement service rejected the invoice reference with id: " + invoiceId, cause);
    }

    public InvoiceReferenceRejectedException(String detail, Throwable cause) {
        super(detail, cause);
    }
}
