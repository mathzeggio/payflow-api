package io.github.mathzeggio.payflow.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Polling publisher for the transactional outbox.
 *
 * <p>Guarantee: at-least-once. An event is marked published only after Kafka
 * acknowledges it; if the process dies between ack and mark, the event is
 * sent again on restart — which is why consumers must be idempotent.
 * Exactly-once end-to-end is an illusion worth naming in interviews:
 * idempotent producer + at-least-once relay + idempotent consumer is how
 * you get effectively-once processing.
 */
@Component
@ConditionalOnProperty(name = "payflow.outbox.relay-enabled", havingValue = "true", matchIfMissing = true)
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxEventRepository repository;
    private final KafkaTemplate<String, String> kafka;
    private final String topic;
    private final int batchSize;

    public OutboxRelay(OutboxEventRepository repository,
                       KafkaTemplate<String, String> kafka,
                       @Value("${payflow.kafka.payments-topic}") String topic,
                       @Value("${payflow.outbox.batch-size:50}") int batchSize) {
        this.repository = repository;
        this.kafka = kafka;
        this.topic = topic;
        this.batchSize = batchSize;
    }

    @Scheduled(fixedDelayString = "${payflow.outbox.poll-interval-ms:1000}")
    @Transactional
    public void publishPending() {
        List<OutboxEvent> pending = repository.findUnpublished(PageRequest.of(0, batchSize));
        for (OutboxEvent event : pending) {
            try {
                // Key = payment id: per-payment ordering within a partition.
                kafka.send(topic, event.getAggregateId().toString(), event.getPayload())
                        .get(10, TimeUnit.SECONDS);
                event.markPublished();
                repository.save(event);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("Outbox relay interrupted", e);
                return;
            } catch (Exception e) {
                event.registerFailedAttempt();
                repository.save(event);
                log.warn("Failed to publish outbox event {} (attempt {}); will retry",
                        event.getId(), event.getAttempts(), e);
                // Stop the batch to preserve ordering; next poll retries.
                return;
            }
        }
    }
}
