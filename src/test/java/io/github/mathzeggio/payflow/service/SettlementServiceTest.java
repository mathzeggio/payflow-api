package io.github.mathzeggio.payflow.service;

import io.github.mathzeggio.payflow.domain.Currency;
import io.github.mathzeggio.payflow.domain.Money;
import io.github.mathzeggio.payflow.domain.Payment;
import io.github.mathzeggio.payflow.domain.PaymentRepository;
import io.github.mathzeggio.payflow.domain.PaymentStatus;
import io.github.mathzeggio.payflow.events.PaymentEvent;
import io.github.mathzeggio.payflow.outbox.OutboxWriter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SettlementServiceTest {

    @Mock PaymentRepository payments;
    @Mock OutboxWriter outbox;

    private Payment paymentTo(String payee) {
        return Payment.create("key", "fp", "payer", payee,
                Money.ofDecimal(new BigDecimal("50.00"), Currency.BRL), null);
    }

    @Test
    void settlesToCompletedAndEmitsEvent() {
        Payment payment = paymentTo("payee-1");
        when(payments.findById(payment.getId())).thenReturn(Optional.of(payment));

        new SettlementService(payments, outbox).settle(payment.getId());

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.COMPLETED);
        verify(outbox).append(eq(PaymentEvent.COMPLETED), eq(payment));
    }

    @Test
    void invalidPayeeKeyFails() {
        Payment payment = paymentTo("invalid-key@pix");
        when(payments.findById(payment.getId())).thenReturn(Optional.of(payment));

        new SettlementService(payments, outbox).settle(payment.getId());

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(payment.getFailureReason()).isEqualTo("PAYEE_KEY_NOT_FOUND");
        verify(outbox).append(eq(PaymentEvent.FAILED), eq(payment));
    }

    @Test
    void duplicateDeliveryIsIgnored() {
        Payment payment = paymentTo("payee-1");
        payment.markProcessing();
        payment.complete();
        when(payments.findById(payment.getId())).thenReturn(Optional.of(payment));

        new SettlementService(payments, outbox).settle(payment.getId());

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.COMPLETED);
        verify(outbox, never()).append(any(), any());
        verify(payments, never()).save(any());
    }
}
