package io.github.mathzeggio.payflow.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaConfig {

    /**
     * 3 partitions: enough to scale consumers while keeping per-payment
     * ordering (same key → same partition). Replication factor 1 is for
     * local/dev; production would use 3 with min.insync.replicas=2.
     */
    @Bean
    NewTopic paymentsTopic(@Value("${payflow.kafka.payments-topic}") String topic) {
        return TopicBuilder.name(topic)
                .partitions(3)
                .replicas(1)
                .build();
    }
}
