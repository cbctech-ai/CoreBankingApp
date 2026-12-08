package com.corebank.account;

/** Codes of the bank's internal (GL) accounts, one per currency. */
public final class InternalAccounts {
    public static final String CASH = "CASH";
    public static final String INTEREST_INCOME = "INTEREST_INCOME";
    public static final String INTEREST_EXPENSE = "INTEREST_EXPENSE";
    public static final String FEE_INCOME = "FEE_INCOME";
    public static final String INSURANCE_PAYABLE = "INSURANCE_PAYABLE";
    public static final String SUSPENSE = "SUSPENSE";

    public static final String[] ALL = {CASH, INTEREST_INCOME, INTEREST_EXPENSE, FEE_INCOME, INSURANCE_PAYABLE, SUSPENSE};

    private InternalAccounts() {}

    public static String number(String code, String currency) {
        return currency + "-" + code;
    }
}
