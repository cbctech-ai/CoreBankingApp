package com.corebank.txn;

public enum TransactionType {
    /** Teller: customer pays cash in. DR cash till, CR customer account. */
    CASH_DEPOSIT,
    /** Teller: customer takes cash out. DR customer account, CR cash till. */
    CASH_WITHDRAWAL,
    /** Funds transfer between two accounts in the same currency. */
    TRANSFER
}
