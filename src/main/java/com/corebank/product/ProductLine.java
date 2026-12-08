package com.corebank.product;

import com.corebank.account.AccountCategory;

/** Top level of the catalogue. Each line has its own arrangement behaviour. */
public enum ProductLine {
    /** Current and savings accounts. */
    ACCOUNTS,
    /** Loans: disbursed at start, repaid by schedule. */
    LENDING,
    /** Term deposits: funded at start, paid back with interest at maturity. */
    DEPOSITS;

    public AccountCategory defaultCategory() {
        return switch (this) {
            case ACCOUNTS -> AccountCategory.CURRENT;
            case LENDING -> AccountCategory.LOAN;
            case DEPOSITS -> AccountCategory.DEPOSIT;
        };
    }
}
