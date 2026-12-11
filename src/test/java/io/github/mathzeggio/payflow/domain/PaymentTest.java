package io.github.mathzeggio.payflow.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentTest {

    private Payment newPayment() {
        return Payment.create("key-1", "fingerprint", "payer", "payee",
                Money.ofDecimal(new BigDecimal("150.75"), Currency.BRL), "invoice");
    }

    @Test
    void happyPathLifecycle() {
        Payment payment = newPayment();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CREATED);

        payment.markProcessing();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PROCESSING);

        payment.complete();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.COMPLETED);
        assertThat(payment.getStatus().isTerminal()).isTrue();
    }

    @Test
    void cannotCompleteBeforeProcessing() {
        Payment payment = newPayment();
        assertThatThrownBy(payment::complete)
                .isInstanceOf(IllegalStateTransitionException.class);
    }

    @Test
    void terminalStatesRejectFurtherTransitions() {
        Payment payment = newPayment();
        payment.markProcessing();
        payment.complete();

        assertThatThrownBy(payment::markProcessing)
                .isInstanceOf(IllegalStateTransitionException.class);
        assertThatThrownBy(() -> payment.fail("too late"))
                .isInstanceOf(IllegalStateTransitionException.class);
    }

    @Test
    void failureRecordsReason() {
        Payment payment = newPayment();
        payment.fail("PAYEE_KEY_NOT_FOUND");
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(payment.getFailureReason()).isEqualTo("PAYEE_KEY_NOT_FOUND");
    }
}
