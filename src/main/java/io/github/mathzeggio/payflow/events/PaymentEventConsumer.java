package io.github.mathzeggio.payflow.events;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.mathzeggio.payflow.service.SettlementService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Consumes the payments topic and drives settlement.
 *
 * <p>Only {@code PaymentCreated} triggers work; {@code PaymentCompleted} /
 * {@code PaymentFailed} are published for downstream consumers (notifications,
 * ledger, reconciliation) and ignored here, which also prevents feedback loops.
 */
@Component
@ConditionalOnProperty(name = "payflow.settlement.consumer-enabled", havingValue = "true", matchIfMissing = true)
public class PaymentEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(PaymentEventConsumer.class);

    private final ObjectMapper objectMapper;
    private final SettlementService settlement;

    public PaymentEventConsumer(ObjectMapper objectMapper, SettlementService settlement) {
        this.objectMapper = objectMapper;
        this.settlement = settlement;
    }

    @KafkaListener(topics = "${payflow.kafka.payments-topic}")
    public void onMessage(String payload) {
        PaymentEvent event;
        try {
            event = objectMapper.readValue(payload, PaymentEvent.class);
        } catch (JsonProcessingException e) {
            // Poison message: log and drop rather than blocking the partition forever.
            // Production would route this to a dead-letter topic.
            log.error("Dropping unparseable payment event: {}", payload, e);
            return;
        }

        if (!PaymentEvent.CREATED.equals(event.eventType())) {
            log.debug("Ignoring {} for payment {}", event.eventType(), event.paymentId());
            return;
        }
        settlement.settle(event.paymentId());
    }
}
