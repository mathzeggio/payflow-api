package io.github.mathzeggio.payflow;

import io.github.mathzeggio.payflow.outbox.OutboxEventRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end API tests against a real (H2, PostgreSQL-mode) database with
 * Flyway migrations applied. Kafka is mocked out and the relay/consumer are
 * disabled; the outbox row is asserted directly in the database.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaymentApiIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired OutboxEventRepository outbox;

    @MockitoBean
    KafkaTemplate<String, String> kafkaTemplate;

    private static final String BODY = """
            {"payerId":"payer-1","payeeId":"payee-1","amount":150.75,"currency":"BRL","description":"Invoice 42"}
            """;

    @Test
    void createThenReplayThenConflict() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", "it-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isCreated())
                .andExpect(header().exists("X-Correlation-Id"))
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.amountMinor").value(15075))
                .andReturn();

        String location = created.getResponse().getHeader("Location");
        assertThat(location).startsWith("/api/v1/payments/");

        // The PaymentCreated event must be in the outbox, same transaction.
        assertThat(outbox.findAll())
                .anyMatch(e -> e.getEventType().equals("PaymentCreated") && e.getPublishedAt() == null);

        // Safe retry: same key + same payload -> original payment, 200.
        mockMvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", "it-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotency-Replayed", "true"))
                .andExpect(jsonPath("$.amountMinor").value(15075));

        // Key reuse with a different payload -> 409 Problem Details.
        mockMvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", "it-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY.replace("150.75", "10.00")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value(containsString("idempotency-conflict")));

        // Fetch + list with filter.
        mockMvc.perform(get(location))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payerId").value("payer-1"));

        mockMvc.perform(get("/api/v1/payments").param("status", "CREATED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    void validationAndMissingKeyReturnProblemDetails() throws Exception {
        mockMvc.perform(post("/api/v1/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").exists());

        mockMvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", "it-key-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"payerId":"","payeeId":"payee-1","amount":-1,"currency":"BRL"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors").isArray());
    }

    @Test
    void unknownPaymentIs404() throws Exception {
        mockMvc.perform(get("/api/v1/payments/00000000-0000-0000-0000-000000000001"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value(containsString("payment-not-found")));
    }
}
