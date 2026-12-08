package com.corebank.ledger;

import java.math.BigDecimal;

/**
 * One side of a posting: either an account (accountNumber) or a P&L category (plCategory).
 * checkFunds: null means use the posting's default.
 */
public record Leg(String accountNumber, String plCategory, LedgerEntry.Side side, BigDecimal amount,
                  String transactionCode, Boolean checkFunds) {

    public static Leg debit(String account, BigDecimal amount) { return new Leg(account, null, LedgerEntry.Side.DEBIT, amount, null, null); }
    public static Leg credit(String account, BigDecimal amount) { return new Leg(account, null, LedgerEntry.Side.CREDIT, amount, null, null); }

    public boolean isPl() { return plCategory != null; }

    public Leg opposite() {
        return new Leg(accountNumber, plCategory, side == LedgerEntry.Side.DEBIT ? LedgerEntry.Side.CREDIT : LedgerEntry.Side.DEBIT,
                amount, transactionCode, false);
    }
}
