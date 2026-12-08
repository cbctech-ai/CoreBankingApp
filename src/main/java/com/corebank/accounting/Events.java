package com.corebank.accounting;

/** Event types raised by the built-in modules. New modules can add their own types and rules. */
public final class Events {
    public static final String CASH_DEPOSIT = "TELLER.CASH.DEPOSIT";
    public static final String CASH_WITHDRAWAL = "TELLER.CASH.WITHDRAWAL";
    public static final String TRANSFER = "FT.TRANSFER";
    public static final String CHARGE = "AA.CHARGE";
    public static final String LOAN_DISBURSE = "LENDING.DISBURSE";
    public static final String LOAN_INSURANCE_PREMIUM = "LENDING.INSURANCE.PREMIUM";
    public static final String LOAN_REPAYMENT = "LENDING.REPAYMENT";
    public static final String DEPOSIT_PLACEMENT = "DEPOSIT.PLACEMENT";
    public static final String DEPOSIT_INTEREST = "DEPOSIT.INTEREST";
    public static final String DEPOSIT_REPAYMENT = "DEPOSIT.REPAYMENT";
    public static final String ACCOUNT_CREDIT_INTEREST = "ACCOUNT.CREDIT.INTEREST";
    /** Daily accruals: amount types ACCRUAL (book) and RELEASE (take back). */
    public static final String LOAN_INTEREST_ACCRUAL = "LENDING.INTEREST.ACCRUAL";
    public static final String DEPOSIT_INTEREST_ACCRUAL = "DEPOSIT.INTEREST.ACCRUAL";
    public static final String ACCOUNT_INTEREST_ACCRUAL = "ACCOUNT.INTEREST.ACCRUAL";
    /** Cross-currency transfer: PRINCIPAL in the debit currency, CONVERTED in the credit currency. */
    public static final String FX_TRANSFER = "FT.TRANSFER.FX";
    /** Close-of-business revaluation of currency positions: GAIN or LOSS in local currency. */
    public static final String FX_REVALUATION = "FX.REVALUATION";

    /** Cash collected from a borrower at a centre meeting, credited to the borrower's savings account. */
    public static final String MFI_COLLECTION = "MFI.CENTRE.COLLECTION";

    private Events() {}
}
