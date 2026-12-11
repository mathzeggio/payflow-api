package io.github.mathzeggio.payflow.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Money as minor units. The API speaks decimal amounts ("150.75"); storage and
 * arithmetic use integer minor units (15075) so there is never a rounding mode
 * to argue about in the database.
 */
public record Money(long amountMinor, Currency currency) {

    public Money {
        if (amountMinor <= 0) {
            throw new IllegalArgumentException("amount must be positive");
        }
        if (currency == null) {
            throw new IllegalArgumentException("currency is required");
        }
    }

    public static Money ofDecimal(BigDecimal amount, Currency currency) {
        if (amount == null) {
            throw new IllegalArgumentException("amount is required");
        }
        // Reject more than 2 decimal places instead of silently rounding money.
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("amount must have at most 2 decimal places");
        }
        long minor = amount.movePointRight(2).longValueExact();
        return new Money(minor, currency);
    }

    public BigDecimal toDecimal() {
        return BigDecimal.valueOf(amountMinor, 2).setScale(2, RoundingMode.UNNECESSARY);
    }
}
