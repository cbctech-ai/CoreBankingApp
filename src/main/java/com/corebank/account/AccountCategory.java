package com.corebank.account;

public enum AccountCategory {
    /** Customer current account, may have an overdraft limit. */
    CURRENT,
    /** Customer savings account, earns credit interest accrued at close of business. */
    SAVINGS,
    /** Holds a loan's principal outstanding (negative balance = customer owes the bank). */
    LOAN,
    /** Holds a term deposit's principal (positive balance = bank owes the customer). */
    DEPOSIT,
    /** Bank's own accounts: cash till, income, expense, payables, suspense. */
    INTERNAL
}
