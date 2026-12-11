package io.github.mathzeggio.payflow.api;

import io.github.mathzeggio.payflow.domain.Currency;
import io.github.mathzeggio.payflow.domain.Payment;
import io.github.mathzeggio.payflow.domain.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentResponse(
        UUID id,
        String payerId,
        String payeeId,
        BigDecimal amount,
        long amountMinor,
        Currency currency,
        PaymentStatus status,
        String failureReason,
        String description,
        Instant createdAt,
        Instant updatedAt
) {
    public static PaymentResponse from(Payment payment) {
        return new PaymentResponse(
                payment.getId(),
                payment.getPayerId(),
                payment.getPayeeId(),
                payment.money().toDecimal(),
                payment.getAmountMinor(),
                payment.getCurrency(),
                payment.getStatus(),
                payment.getFailureReason(),
                payment.getDescription(),
                payment.getCreatedAt(),
                payment.getUpdatedAt());
    }
}
