package com.corebank.account;

/** Codes of the bank's internal accounts (balance-sheet items), one per currency. */
public final class InternalAccounts {
    public static final String CASH = "CASH";
    public static final String INSURANCE_PAYABLE = "INSURANCE_PAYABLE";
    public static final String SUSPENSE = "SUSPENSE";
    /** Interest earned on loans but not yet received (asset). */
    public static final String INTEREST_RECEIVABLE = "INTEREST_RECEIVABLE";
    /** Interest owed on deposits and accounts but not yet paid (liability). */
    public static final String INTEREST_PAYABLE = "INTEREST_PAYABLE";
    /** Currency position: the other side of every cross-currency deal, one per currency. */
    public static final String POSITION = "POSITION";

    /** Income and expense are not internal accounts: they are booked to P&L categories. */
    public static final String[] ALL = {CASH, INSURANCE_PAYABLE, SUSPENSE, INTEREST_RECEIVABLE, INTEREST_PAYABLE, POSITION};

    private InternalAccounts() {}

    public static String number(String code, String currency) {
        return currency + "-" + code;
    }
}
