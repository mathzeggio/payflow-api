package io.github.mathzeggio.payflow.service;

import io.github.mathzeggio.payflow.domain.Money;

public record CreatePaymentCommand(
        String payerId,
        String payeeId,
        Money money,
        String description
) {
}
