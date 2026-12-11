package io.github.mathzeggio.payflow.domain;

import java.util.UUID;

public class IllegalStateTransitionException extends RuntimeException {

    public IllegalStateTransitionException(UUID paymentId, PaymentStatus from, PaymentStatus to) {
        super("Payment %s cannot transition from %s to %s".formatted(paymentId, from, to));
    }
}
