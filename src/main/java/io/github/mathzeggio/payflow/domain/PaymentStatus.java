package io.github.mathzeggio.payflow.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * Payment lifecycle.
 *
 * <pre>
 * CREATED ──▶ PROCESSING ──▶ COMPLETED
 *    │             │
 *    └─────────────┴───────▶ FAILED
 * </pre>
 *
 * COMPLETED and FAILED are terminal. Guarding transitions here (instead of
 * scattering if-checks across services) is what makes duplicate Kafka
 * deliveries and racing settlement attempts safe.
 */
public enum PaymentStatus {
    CREATED,
    PROCESSING,
    COMPLETED,
    FAILED;

    private static final java.util.Map<PaymentStatus, Set<PaymentStatus>> ALLOWED = java.util.Map.of(
            CREATED, EnumSet.of(PROCESSING, FAILED),
            PROCESSING, EnumSet.of(COMPLETED, FAILED),
            COMPLETED, EnumSet.noneOf(PaymentStatus.class),
            FAILED, EnumSet.noneOf(PaymentStatus.class)
    );

    public boolean canTransitionTo(PaymentStatus target) {
        return ALLOWED.get(this).contains(target);
    }

    public boolean isTerminal() {
        return this == COMPLETED || this == FAILED;
    }
}
