package com.corebank.txn;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

/**
 * CASH_DEPOSIT needs creditAccount; CASH_WITHDRAWAL needs debitAccount; TRANSFER needs both.
 * charge is an optional fee taken from the debit account (or credit account for deposits).
 */
public record TransactionRequest(
        @NotNull TransactionType type,
        String debitAccount,
        String creditAccount,
        @NotNull @DecimalMin(value = "0.01") BigDecimal amount,
        @PositiveOrZero BigDecimal charge,
        String narrative) {
}
