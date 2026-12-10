package org.example.achat.procurement.application;

/**
 * A downstream business rejection of a supplier, operator, or product reference.
 * It is deliberately distinct from a dependency outage and is never retried.
 */
public class ExternalReferenceRejectedException extends RuntimeException {

    public ExternalReferenceRejectedException(String service, String referenceType, Long id, Throwable cause) {
        super(service + " service rejected the " + referenceType + " reference with id: " + id, cause);
    }
}
