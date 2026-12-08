package com.corebank.ledger;

import java.math.BigDecimal;

/** One side of a posting request. */
public record Leg(String accountNumber, LedgerEntry.Side side, BigDecimal amount) {
    public static Leg debit(String account, BigDecimal amount) { return new Leg(account, LedgerEntry.Side.DEBIT, amount); }
    public static Leg credit(String account, BigDecimal amount) { return new Leg(account, LedgerEntry.Side.CREDIT, amount); }
}
