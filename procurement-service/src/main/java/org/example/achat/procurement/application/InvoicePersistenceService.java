package org.example.achat.procurement.application;

import jakarta.persistence.EntityManager;
import org.example.achat.procurement.domain.Invoice;
import org.example.achat.procurement.domain.InvoiceLine;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Inserts a freshly projected invoice into the query model. The aggregate ID is allocated
 * before the command is dispatched and the JPA entity uses IDENTITY generation, so a native
 * INSERT is used to store the pre-assigned identifier without Hibernate treating the entity
 * as detached.
 */
@Service
public class InvoicePersistenceService {

    private final EntityManager entityManager;

    public InvoicePersistenceService(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Transactional
    public void save(Invoice invoice, List<InvoiceLine> lines) {
        entityManager.createNativeQuery("""
                        INSERT INTO invoices
                          (id_facture, montant_remise, montant_facture, date_creation_facture,
                           date_derniere_modification_facture, archivee, supplier_id)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """)
                .setParameter(1, invoice.getIdFacture())
                .setParameter(2, invoice.getMontantRemise())
                .setParameter(3, invoice.getMontantFacture())
                .setParameter(4, invoice.getDateCreationFacture())
                .setParameter(5, invoice.getDateDerniereModificationFacture())
                .setParameter(6, invoice.getArchivee())
                .setParameter(7, invoice.getFournisseurId())
                .executeUpdate();

        for (InvoiceLine line : lines) {
            entityManager.createNativeQuery("""
                            INSERT INTO invoice_lines
                              (qte_commandee, prix_total_detail, pourcentage_remise, montant_remise,
                               product_id, product_code, product_label, product_price,
                               product_stock_id, product_category_id, invoice_id)
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                            """)
                    .setParameter(1, line.getQteCommandee())
                    .setParameter(2, line.getPrixTotalDetail())
                    .setParameter(3, line.getPourcentageRemise())
                    .setParameter(4, line.getMontantRemise())
                    .setParameter(5, line.getProductId())
                    .setParameter(6, line.getProductCode())
                    .setParameter(7, line.getProductLabel())
                    .setParameter(8, line.getProductPrice())
                    .setParameter(9, line.getProductStockId())
                    .setParameter(10, line.getProductCategoryId())
                    .setParameter(11, invoice.getIdFacture())
                    .executeUpdate();
        }
    }
}
