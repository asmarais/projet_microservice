package org.example.achat.procurement.application;

import feign.FeignException;

/**
 * Fail-closed fallback shared by the protected Product, Supplier, and User
 * reference calls. It distinguishes a missing reference, a downstream business
 * rejection, and dependency unavailability without fabricating reference data.
 */
final class ExternalReferenceFallbacks {

    private ExternalReferenceFallbacks() {
    }

    static <T> T referenceFallback(String service, String referenceType, Long id, Throwable failure) {
        if (failure instanceof FeignException.NotFound) {
            throw new ExternalReferenceNotFoundException(referenceType, id);
        }
        if (isBusinessRejection(failure)) {
            throw new ExternalReferenceRejectedException(service, referenceType, id, failure);
        }
        throw new DependencyUnavailableException(service, failure);
    }

    private static boolean isBusinessRejection(Throwable failure) {
        return failure instanceof FeignException feign
                && feign.status() >= 400
                && feign.status() < 500;
    }
}
