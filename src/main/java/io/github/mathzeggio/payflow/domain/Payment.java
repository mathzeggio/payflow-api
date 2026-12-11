package io.github.mathzeggio.payflow.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "payments")
public class Payment {

    @Id
    private UUID id;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 128)
    private String idempotencyKey;

    /** SHA-256 of the canonical create-request; detects key reuse with a different payload. */
    @Column(name = "request_fingerprint", nullable = false, length = 64)
    private String requestFingerprint;

    @Column(name = "payer_id", nullable = false, length = 128)
    private String payerId;

    @Column(name = "payee_id", nullable = false, length = 128)
    private String payeeId;

    @Column(name = "amount_minor", nullable = false)
    private long amountMinor;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 3)
    private Currency currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private PaymentStatus status;

    @Column(name = "failure_reason", length = 255)
    private String failureReason;

    @Column(length = 255)
    private String description;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Payment() {
        // JPA
    }

    private Payment(UUID id, String idempotencyKey, String requestFingerprint,
                    String payerId, String payeeId, Money money, String description, Instant now) {
        this.id = id;
        this.idempotencyKey = idempotencyKey;
        this.requestFingerprint = requestFingerprint;
        this.payerId = payerId;
        this.payeeId = payeeId;
        this.amountMinor = money.amountMinor();
        this.currency = money.currency();
        this.description = description;
        this.status = PaymentStatus.CREATED;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static Payment create(String idempotencyKey, String requestFingerprint,
                                 String payerId, String payeeId, Money money, String description) {
        return new Payment(UUID.randomUUID(), idempotencyKey, requestFingerprint,
                payerId, payeeId, money, description, Instant.now());
    }

    public void markProcessing() {
        transitionTo(PaymentStatus.PROCESSING);
    }

    public void complete() {
        transitionTo(PaymentStatus.COMPLETED);
    }

    public void fail(String reason) {
        transitionTo(PaymentStatus.FAILED);
        this.failureReason = reason;
    }

    private void transitionTo(PaymentStatus target) {
        if (!status.canTransitionTo(target)) {
            throw new IllegalStateTransitionException(id, status, target);
        }
        this.status = target;
        this.updatedAt = Instant.now();
    }

    public Money money() {
        return new Money(amountMinor, currency);
    }

    public UUID getId() { return id; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getRequestFingerprint() { return requestFingerprint; }
    public String getPayerId() { return payerId; }
    public String getPayeeId() { return payeeId; }
    public long getAmountMinor() { return amountMinor; }
    public Currency getCurrency() { return currency; }
    public PaymentStatus getStatus() { return status; }
    public String getFailureReason() { return failureReason; }
    public String getDescription() { return description; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    @Override
    public boolean equals(Object o) {
        return o instanceof Payment other && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }
}
