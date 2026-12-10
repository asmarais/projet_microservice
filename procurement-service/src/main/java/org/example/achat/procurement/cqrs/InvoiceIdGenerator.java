package org.example.achat.procurement.cqrs;

import org.example.achat.procurement.infrastructure.persistence.InvoiceRepository;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Allocates the numeric aggregate identifier before a command is dispatched, preserving the
 * legacy REST contract where {@code idFacture} is a {@code BIGINT} auto-increment value.
 *
 * <p>The counter is seeded from the maximum value already present in the query model. This
 * service runs as a single instance in the deployment; a multi-instance deployment would
 * replace this with a database sequence or a Snowflake-style generator.</p>
 */
@Component
public class InvoiceIdGenerator {

    private final AtomicLong next = new AtomicLong(-1);
    private final InvoiceRepository repository;

    public InvoiceIdGenerator(InvoiceRepository repository) {
        this.repository = repository;
    }

    public Long nextId() {
        if (next.get() < 0) {
            synchronized (this) {
                if (next.get() < 0) {
                    next.set(repository.findMaxId() + 1);
                }
            }
        }
        return next.getAndIncrement();
    }
}
