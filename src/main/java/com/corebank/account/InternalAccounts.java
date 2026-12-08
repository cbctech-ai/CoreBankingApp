package com.corebank.account;

/** Codes of the bank's internal accounts (balance-sheet items), one per currency. */
public final class InternalAccounts {
    public static final String CASH = "CASH";
    public static final String INSURANCE_PAYABLE = "INSURANCE_PAYABLE";
    public static final String SUSPENSE = "SUSPENSE";

    /** Income and expense are not internal accounts: they are booked to P&L categories. */
    public static final String[] ALL = {CASH, INSURANCE_PAYABLE, SUSPENSE};

    private InternalAccounts() {}

    public static String number(String code, String currency) {
        return currency + "-" + code;
    }
}
