package org.example.achat.procurement.cqrs.line;

import java.io.Serializable;

/**
 * Serializable value object carried inside CQRS commands and events.
 * Mirrors the product snapshot stored on the read-side {@code invoice_lines} projection.
 */
public record InvoiceLineData(
        Integer qteCommandee,
        Integer pourcentageRemise,
        float montantRemise,
        float prixTotalDetail,
        Long productId,
        String productCode,
        String productLabel,
        Float productPrice,
        Long productStockId,
        Long productCategoryId) implements Serializable {
}
