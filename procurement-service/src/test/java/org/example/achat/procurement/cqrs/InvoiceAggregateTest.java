package org.example.achat.procurement.cqrs;

import org.axonframework.test.aggregate.AggregateTestFixture;
import org.example.achat.procurement.cqrs.aggregate.InvoiceAggregate;
import org.example.achat.procurement.cqrs.command.AssignOperatorCommand;
import org.example.achat.procurement.cqrs.command.CancelInvoiceCommand;
import org.example.achat.procurement.cqrs.command.CreateInvoiceCommand;
import org.example.achat.procurement.cqrs.event.InvoiceCancelledEvent;
import org.example.achat.procurement.cqrs.event.InvoiceCreatedEvent;
import org.example.achat.procurement.cqrs.event.OperatorAssignedEvent;
import org.example.achat.procurement.cqrs.line.InvoiceLineData;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Event-sourcing unit tests: commands must produce the expected domain events. */
class InvoiceAggregateTest {

    private final AggregateTestFixture<InvoiceAggregate> fixture =
            new AggregateTestFixture<>(InvoiceAggregate.class);

    private final LocalDate date = LocalDate.of(2026, 11, 18);

    private CreateInvoiceCommand createCommand() {
        return new CreateInvoiceCommand(
                10L, 0f, 30f, date, null, false, 1L,
                List.of(new InvoiceLineData(3, 10, 3f, 27f, 42L,
                        "P-42", "Product", 10f, null, 2L)));
    }

    private InvoiceCreatedEvent createdEvent() {
        return new InvoiceCreatedEvent(
                10L, 0f, 30f, date, null, false, 1L,
                List.of(new InvoiceLineData(3, 10, 3f, 27f, 42L,
                        "P-42", "Product", 10f, null, 2L)));
    }

    @Test
    void createProducesInvoiceCreatedEvent() {
        fixture.givenNoPriorActivity()
                .when(createCommand())
                .expectEvents(createdEvent());
    }

    @Test
    void cancelProducesInvoiceCancelledEvent() {
        fixture.given(createdEvent())
                .when(new CancelInvoiceCommand(10L))
                .expectEvents(new InvoiceCancelledEvent(10L, LocalDate.now()));
    }

    @Test
    void assignOperatorProducesOperatorAssignedEvent() {
        fixture.given(createdEvent())
                .when(new AssignOperatorCommand(10L, 5L))
                .expectEvents(new OperatorAssignedEvent(10L, 5L));
    }

    @Test
    void archivedInvoiceRejectsOperatorAssignment() {
        fixture.given(createdEvent(), new InvoiceCancelledEvent(10L, date))
                .when(new AssignOperatorCommand(10L, 5L))
                .expectException(IllegalStateException.class);
    }
}
