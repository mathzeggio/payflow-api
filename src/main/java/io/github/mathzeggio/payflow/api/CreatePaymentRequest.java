package io.github.mathzeggio.payflow.api;

import io.github.mathzeggio.payflow.domain.Currency;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

@Schema(description = "Create a payment. Amount is a decimal in major units (e.g. 150.75 = R$ 150.75).")
public record CreatePaymentRequest(

        @Schema(example = "payer-123", description = "Payer identifier (account or Pix key)")
        @NotBlank @Size(max = 128)
        String payerId,

        @Schema(example = "payee-456", description = "Payee identifier (account or Pix key)")
        @NotBlank @Size(max = 128)
        String payeeId,

        @Schema(example = "150.75")
        @NotNull
        @DecimalMin(value = "0.01", message = "amount must be at least 0.01")
        @Digits(integer = 15, fraction = 2, message = "amount must have at most 2 decimal places")
        BigDecimal amount,

        @Schema(example = "BRL")
        @NotNull
        Currency currency,

        @Schema(example = "Invoice #42", nullable = true)
        @Size(max = 255)
        String description
) {
}
