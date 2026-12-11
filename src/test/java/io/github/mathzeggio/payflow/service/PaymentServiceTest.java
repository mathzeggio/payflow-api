package io.github.mathzeggio.payflow.service;

import io.github.mathzeggio.payflow.domain.Currency;
import io.github.mathzeggio.payflow.domain.Money;
import io.github.mathzeggio.payflow.domain.Payment;
import io.github.mathzeggio.payflow.domain.PaymentRepository;
import io.github.mathzeggio.payflow.outbox.OutboxWriter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock PaymentRepository payments;
    @Mock OutboxWriter outbox;
    @Mock PlatformTransactionManager transactionManager;

    PaymentService service;

    private final CreatePaymentCommand command = new CreatePaymentCommand(
            "payer-1", "payee-1", Money.ofDecimal(new BigDecimal("99.90"), Currency.BRL), "order 1");

    @BeforeEach
    void setUp() {
        service = new PaymentService(payments, outbox, transactionManager);
    }

    @Test
    void createsPaymentAndOutboxEventForNewKey() {
        when(payments.findByIdempotencyKey("key-1")).thenReturn(Optional.empty());
        when(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(new SimpleTransactionStatus());

        PaymentService.CreateResult result = service.create("key-1", command);

        assertThat(result.replayed()).isFalse();
        assertThat(result.payment().getAmountMinor()).isEqualTo(9990L);
        verify(payments).saveAndFlush(any(Payment.class));
        verify(outbox).append(any(), any(Payment.class));
    }

    @Test
    void replayWithSamePayloadReturnsOriginal() {
        Payment original = Payment.create("key-1", RequestFingerprint.of(command),
                "payer-1", "payee-1", command.money(), "order 1");
        when(payments.findByIdempotencyKey("key-1")).thenReturn(Optional.of(original));

        PaymentService.CreateResult result = service.create("key-1", command);

        assertThat(result.replayed()).isTrue();
        assertThat(result.payment().getId()).isEqualTo(original.getId());
        verify(payments, never()).saveAndFlush(any());
    }

    @Test
    void sameKeyDifferentPayloadConflicts() {
        Payment original = Payment.create("key-1", RequestFingerprint.of(command),
                "payer-1", "payee-1", command.money(), "order 1");
        when(payments.findByIdempotencyKey("key-1")).thenReturn(Optional.of(original));

        var differentAmount = new CreatePaymentCommand("payer-1", "payee-1",
                Money.ofDecimal(new BigDecimal("10.00"), Currency.BRL), "order 1");

        assertThatThrownBy(() -> service.create("key-1", differentAmount))
                .isInstanceOf(IdempotencyConflictException.class);
    }
}
