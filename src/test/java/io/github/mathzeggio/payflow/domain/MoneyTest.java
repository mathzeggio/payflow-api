package io.github.mathzeggio.payflow.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MoneyTest {

    @Test
    void convertsDecimalToMinorUnits() {
        Money money = Money.ofDecimal(new BigDecimal("150.75"), Currency.BRL);
        assertThat(money.amountMinor()).isEqualTo(15075L);
        assertThat(money.toDecimal()).isEqualByComparingTo("150.75");
    }

    @Test
    void wholeAmountsWork() {
        assertThat(Money.ofDecimal(new BigDecimal("10"), Currency.USD).amountMinor()).isEqualTo(1000L);
        assertThat(Money.ofDecimal(new BigDecimal("0.01"), Currency.BRL).amountMinor()).isEqualTo(1L);
    }

    @Test
    void rejectsMoreThanTwoDecimalPlacesInsteadOfRounding() {
        assertThatThrownBy(() -> Money.ofDecimal(new BigDecimal("10.999"), Currency.BRL))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsZeroAndNegative() {
        assertThatThrownBy(() -> Money.ofDecimal(BigDecimal.ZERO, Currency.BRL))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Money.ofDecimal(new BigDecimal("-5.00"), Currency.BRL))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
