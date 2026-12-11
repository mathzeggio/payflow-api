package io.github.mathzeggio.payflow;

import io.github.mathzeggio.payflow.domain.Currency;
import io.github.mathzeggio.payflow.domain.Money;
import io.github.mathzeggio.payflow.domain.Payment;
import io.github.mathzeggio.payflow.domain.PaymentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies Flyway migrations + JPA mappings against real PostgreSQL.
 * Runs in CI (Docker available); skipped automatically where Docker is not.
 */
@SpringBootTest(properties = {
        "payflow.outbox.relay-enabled=false",
        "payflow.settlement.consumer-enabled=false"
})
@Testcontainers(disabledWithoutDocker = true)
class PostgresMigrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired PaymentRepository payments;

    @MockitoBean
    KafkaTemplate<String, String> kafkaTemplate;

    @Test
    void migrationsApplyAndPaymentRoundTrips() {
        Payment saved = payments.save(Payment.create("tc-key", "fp", "payer", "payee",
                Money.ofDecimal(new BigDecimal("42.00"), Currency.USD), null));

        assertThat(payments.findByIdempotencyKey("tc-key"))
                .get()
                .extracting(Payment::getId)
                .isEqualTo(saved.getId());
    }
}
