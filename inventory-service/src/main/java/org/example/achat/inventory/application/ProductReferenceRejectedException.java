package org.example.achat.inventory.application;

/**
 * A downstream business rejection of a product reference. This is not a service
 * outage and must not be retried or reported as unavailability.
 */
public class ProductReferenceRejectedException extends RuntimeException {

    public ProductReferenceRejectedException(Long productId, Throwable cause) {
        super("Product Service rejected the reference for product id: " + productId, cause);
    }
}
