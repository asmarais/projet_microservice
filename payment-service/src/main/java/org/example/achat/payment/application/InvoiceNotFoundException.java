package org.example.achat.payment.application;

public class InvoiceNotFoundException extends RuntimeException {

    public InvoiceNotFoundException(Long invoiceId) {
        super("Invoice not found with id: " + invoiceId);
    }

    public InvoiceNotFoundException(String detail) {
        super(detail);
    }
}
