package io.github.mathzeggio.payflow.events;

import io.github.mathzeggio.payflow.domain.Currency;
import io.github.mathzeggio.payflow.domain.Payment;
import io.github.mathzeggio.payflow.domain.PaymentStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * Integration event published to {@code payflow.payments.events}.
 * {@code eventId} lets consumers deduplicate; {@code paymentId} is the Kafka
 * message key so all events for one payment stay ordered in one partition.
 */
public record PaymentEvent(
        UUID eventId,
        String eventType,
        UUID paymentId,
        PaymentStatus status,
        String payerId,
        String payeeId,
        long amountMinor,
        Currency currency,
        Instant occurredAt
) {
    public static final String CREATED = "PaymentCreated";
    public static final String COMPLETED = "PaymentCompleted";
    public static final String FAILED = "PaymentFailed";

    public static PaymentEvent of(String eventType, Payment payment) {
        return new PaymentEvent(
                UUID.randomUUID(),
                eventType,
                payment.getId(),
                payment.getStatus(),
                payment.getPayerId(),
                payment.getPayeeId(),
                payment.getAmountMinor(),
                payment.getCurrency(),
                Instant.now());
    }
}
