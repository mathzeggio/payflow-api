package io.github.mathzeggio.payflow.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.mathzeggio.payflow.domain.Payment;
import io.github.mathzeggio.payflow.events.PaymentEvent;
import org.springframework.stereotype.Component;

/**
 * Appends an event to the outbox. Must be called inside the caller's
 * transaction so the state change and the event commit (or roll back)
 * together — that atomicity is the whole point of the pattern.
 */
@Component
public class OutboxWriter {

    private final OutboxEventRepository repository;
    private final ObjectMapper objectMapper;

    public OutboxWriter(OutboxEventRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    public void append(String eventType, Payment payment) {
        PaymentEvent event = PaymentEvent.of(eventType, payment);
        try {
            repository.save(new OutboxEvent(payment.getId(), eventType, objectMapper.writeValueAsString(event)));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize " + eventType + " event", e);
        }
    }
}
