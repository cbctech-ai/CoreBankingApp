package com.corebank.txn;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * CASH_DEPOSIT needs creditAccount; CASH_WITHDRAWAL needs debitAccount; TRANSFER needs both.
 * charge is an optional fee taken from the debit account (or credit account for deposits).
 * A TRANSFER between accounts in different currencies converts at the customer rate when authorised.
 * valueDate is optional: a later date books the entries at close of business on that date (forward-valued),
 * an earlier one (up to 30 days back) books them today with that value date.
 */
public record TransactionRequest(
        @NotNull TransactionType type,
        String debitAccount,
        String creditAccount,
        @NotNull @DecimalMin(value = "0.01") BigDecimal amount,
        @PositiveOrZero BigDecimal charge,
        String narrative,
        LocalDate valueDate) {

    public TransactionRequest(TransactionType type, String debitAccount, String creditAccount, BigDecimal amount,
                              BigDecimal charge, String narrative) {
        this(type, debitAccount, creditAccount, amount, charge, narrative, null);
    }
}
