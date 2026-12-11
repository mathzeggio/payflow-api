package io.github.mathzeggio.payflow.service;

import io.github.mathzeggio.payflow.domain.Payment;
import io.github.mathzeggio.payflow.domain.PaymentRepository;
import io.github.mathzeggio.payflow.domain.PaymentStatus;
import io.github.mathzeggio.payflow.events.PaymentEvent;
import io.github.mathzeggio.payflow.outbox.OutboxWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentRepository payments;
    private final OutboxWriter outbox;
    private final TransactionTemplate transactions;

    public PaymentService(PaymentRepository payments, OutboxWriter outbox,
                          PlatformTransactionManager transactionManager) {
        this.payments = payments;
        this.outbox = outbox;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** Result of a create call: the payment, and whether this was an idempotent replay. */
    public record CreateResult(Payment payment, boolean replayed) {
    }

    /**
     * Idempotent creation.
     *
     * <ul>
     *   <li>New key → create payment + PaymentCreated outbox event atomically.</li>
     *   <li>Known key, same payload → return the original payment (safe retry).</li>
     *   <li>Known key, different payload → {@link IdempotencyConflictException} (409).</li>
     * </ul>
     *
     * The unique constraint on {@code idempotency_key} is the ultimate guard:
     * if two identical requests race, one insert wins and the loser re-reads
     * the winner's row instead of creating a duplicate charge.
     */
    public CreateResult create(String idempotencyKey, CreatePaymentCommand command) {
        String fingerprint = RequestFingerprint.of(command);

        var existing = payments.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return replayOrConflict(existing.get(), fingerprint, idempotencyKey);
        }

        try {
            Payment created = transactions.execute(status -> {
                Payment payment = Payment.create(idempotencyKey, fingerprint,
                        command.payerId(), command.payeeId(), command.money(), command.description());
                payments.saveAndFlush(payment);
                outbox.append(PaymentEvent.CREATED, payment);
                return payment;
            });
            log.info("Payment {} created ({} {} from {} to {})",
                    created.getId(), created.getAmountMinor(), created.getCurrency(),
                    created.getPayerId(), created.getPayeeId());
            return new CreateResult(created, false);
        } catch (DataIntegrityViolationException race) {
            // Lost a concurrent insert race on the idempotency key: the winner's
            // row is now visible, so treat this exactly like a replay.
            Payment winner = payments.findByIdempotencyKey(idempotencyKey)
                    .orElseThrow(() -> race);
            return replayOrConflict(winner, fingerprint, idempotencyKey);
        }
    }

    private CreateResult replayOrConflict(Payment existing, String fingerprint, String idempotencyKey) {
        if (!existing.getRequestFingerprint().equals(fingerprint)) {
            throw new IdempotencyConflictException(idempotencyKey);
        }
        log.info("Idempotent replay for key '{}' -> payment {}", idempotencyKey, existing.getId());
        return new CreateResult(existing, true);
    }

    @Transactional(readOnly = true)
    public Payment getById(UUID id) {
        return payments.findById(id).orElseThrow(() -> new PaymentNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public Page<Payment> list(PaymentStatus status, Pageable pageable) {
        return status == null
                ? payments.findAll(pageable)
                : payments.findByStatus(status, pageable);
    }
}
