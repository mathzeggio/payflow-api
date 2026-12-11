package io.github.mathzeggio.payflow.service;

import io.github.mathzeggio.payflow.domain.Payment;
import io.github.mathzeggio.payflow.domain.PaymentRepository;
import io.github.mathzeggio.payflow.events.PaymentEvent;
import io.github.mathzeggio.payflow.outbox.OutboxWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Simulates the settlement leg (in production: a PSP / Pix SPI call).
 *
 * <p>Idempotent by design: Kafka gives at-least-once delivery, so this method
 * must tolerate seeing the same PaymentCreated event twice. Terminal payments
 * are ignored, and the state machine rejects any illegal re-transition.
 */
@Service
public class SettlementService {

    private static final Logger log = LoggerFactory.getLogger(SettlementService.class);

    private final PaymentRepository payments;
    private final OutboxWriter outbox;

    public SettlementService(PaymentRepository payments, OutboxWriter outbox) {
        this.payments = payments;
        this.outbox = outbox;
    }

    @Transactional
    public void settle(UUID paymentId) {
        Payment payment = payments.findById(paymentId).orElse(null);
        if (payment == null) {
            log.warn("Settlement requested for unknown payment {}; ignoring", paymentId);
            return;
        }
        if (payment.getStatus().isTerminal()) {
            log.info("Duplicate settlement for payment {} already {}; ignoring",
                    paymentId, payment.getStatus());
            return;
        }

        if (payment.getStatus() == io.github.mathzeggio.payflow.domain.PaymentStatus.CREATED) {
            payment.markProcessing();
        }

        String rejection = simulatePspDecision(payment);
        if (rejection != null) {
            payment.fail(rejection);
            payments.save(payment);
            outbox.append(PaymentEvent.FAILED, payment);
            log.info("Payment {} FAILED: {}", paymentId, rejection);
        } else {
            payment.complete();
            payments.save(payment);
            outbox.append(PaymentEvent.COMPLETED, payment);
            log.info("Payment {} COMPLETED", paymentId);
        }
    }

    /**
     * Deterministic stand-in for a PSP decision so the failure path is easy to
     * demo and test: payee keys containing "invalid" are rejected, mirroring
     * an unregistered Pix key.
     */
    private String simulatePspDecision(Payment payment) {
        if (payment.getPayeeId().toLowerCase().contains("invalid")) {
            return "PAYEE_KEY_NOT_FOUND";
        }
        return null;
    }
}
