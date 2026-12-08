package com.corebank.accounting;

import com.corebank.ledger.LedgerEntry.Side;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

import static com.corebank.ledger.LedgerEntry.Side.CREDIT;
import static com.corebank.ledger.LedgerEntry.Side.DEBIT;

/** Starter accounting setup: transaction codes, P&L categories, chart of GL lines, GL mappings and event rules. */
@Component
public class AccountingSeeder {

    public static final String PL_LOAN_INTEREST = "PL50000";
    public static final String PL_FEES = "PL51000";
    public static final String PL_ACCOUNT_INTEREST = "PL60000";
    public static final String PL_DEPOSIT_INTEREST = "PL61000";

    private final TransactionCodeRepository codes;
    private final PlCategoryRepository pl;
    private final GlLineRepository gl;
    private final GlMappingRepository mappings;
    private final AccountingService accounting;

    public AccountingSeeder(TransactionCodeRepository codes, PlCategoryRepository pl, GlLineRepository gl,
                            GlMappingRepository mappings, AccountingService accounting) {
        this.codes = codes;
        this.pl = pl;
        this.gl = gl;
        this.mappings = mappings;
        this.accounting = accounting;
    }

    @Transactional
    public void seedIfEmpty() {
        if (codes.count() > 0) return;

        code("101", "Cash deposit", "Cash received", "Cash deposit");
        code("102", "Cash withdrawal", "Cash withdrawal", "Cash paid out");
        code("110", "Funds transfer", "Transfer out", "Transfer in");
        code("150", "Charge", "Charge", "Charge income");
        code("200", "Loan disbursement", "Loan drawdown", "Loan proceeds");
        code("201", "Loan principal repayment", "Loan repayment", "Principal repaid");
        code("202", "Loan interest", "Loan interest", "Interest received");
        code("210", "Loan insurance premium", "Insurance premium", "Premium collected");
        code("300", "Deposit placement", "Deposit placed", "Deposit received");
        code("301", "Deposit interest", "Interest expense", "Deposit interest");
        code("302", "Deposit repayment", "Deposit repaid", "Deposit proceeds");
        code("400", "Credit interest", "Interest expense", "Credit interest");

        pl.save(new PlCategory(PL_LOAN_INTEREST, "Interest income on loans", PlCategory.Type.INCOME));
        pl.save(new PlCategory(PL_FEES, "Fees and charges", PlCategory.Type.INCOME));
        pl.save(new PlCategory(PL_ACCOUNT_INTEREST, "Credit interest on accounts", PlCategory.Type.EXPENSE));
        pl.save(new PlCategory(PL_DEPOSIT_INTEREST, "Interest on term deposits", PlCategory.Type.EXPENSE));

        gl.save(new GlLine("GL1000", "Cash", GlLine.Type.ASSET, 10));
        gl.save(new GlLine("GL1100", "Loans to customers", GlLine.Type.ASSET, 20));
        gl.save(new GlLine("GL1150", "Overdrawn accounts", GlLine.Type.ASSET, 30));
        gl.save(new GlLine("GL1900", "Suspense", GlLine.Type.ASSET, 90));
        gl.save(new GlLine("GL2000", "Current accounts", GlLine.Type.LIABILITY, 100));
        gl.save(new GlLine("GL2100", "Savings accounts", GlLine.Type.LIABILITY, 110));
        gl.save(new GlLine("GL2200", "Term deposits", GlLine.Type.LIABILITY, 120));
        gl.save(new GlLine("GL2500", "Insurance premiums payable", GlLine.Type.LIABILITY, 150));
        gl.save(new GlLine("GL3000", "Share capital and reserves", GlLine.Type.EQUITY, 200));
        gl.save(new GlLine("GL4000", "Interest income", GlLine.Type.INCOME, 300));
        gl.save(new GlLine("GL4100", "Fee and commission income", GlLine.Type.INCOME, 310));
        gl.save(new GlLine("GL5000", "Interest expense", GlLine.Type.EXPENSE, 400));

        map(GlMapping.SourceType.ACCOUNT_CATEGORY, "CURRENT", "GL2000", "GL1150");
        map(GlMapping.SourceType.ACCOUNT_CATEGORY, "SAVINGS", "GL2100", "GL1150");
        map(GlMapping.SourceType.ACCOUNT_CATEGORY, "LOAN", "GL1100", null);
        map(GlMapping.SourceType.ACCOUNT_CATEGORY, "DEPOSIT", "GL2200", null);
        map(GlMapping.SourceType.INTERNAL_CODE, "CASH", "GL1000", null);
        map(GlMapping.SourceType.INTERNAL_CODE, "INSURANCE_PAYABLE", "GL2500", null);
        map(GlMapping.SourceType.INTERNAL_CODE, "SUSPENSE", "GL1900", null);
        map(GlMapping.SourceType.PL_CATEGORY, PL_LOAN_INTEREST, "GL4000", null);
        map(GlMapping.SourceType.PL_CATEGORY, PL_FEES, "GL4100", null);
        map(GlMapping.SourceType.PL_CATEGORY, PL_ACCOUNT_INTEREST, "GL5000", null);
        map(GlMapping.SourceType.PL_CATEGORY, PL_DEPOSIT_INTEREST, "GL5000", null);

        rule(Events.CASH_DEPOSIT,
                leg(DEBIT, "INTERNAL:CASH", "PRINCIPAL", "101", false), leg(CREDIT, "ROLE:CUSTOMER", "PRINCIPAL", "101", false),
                leg(DEBIT, "ROLE:CUSTOMER", "CHARGE", "150", true), leg(CREDIT, "PL:" + PL_FEES, "CHARGE", "150", false));
        rule(Events.CASH_WITHDRAWAL,
                leg(DEBIT, "ROLE:CUSTOMER", "PRINCIPAL", "102", true), leg(CREDIT, "INTERNAL:CASH", "PRINCIPAL", "102", false),
                leg(DEBIT, "ROLE:CUSTOMER", "CHARGE", "150", true), leg(CREDIT, "PL:" + PL_FEES, "CHARGE", "150", false));
        rule(Events.TRANSFER,
                leg(DEBIT, "ROLE:DEBIT", "PRINCIPAL", "110", true), leg(CREDIT, "ROLE:CREDIT", "PRINCIPAL", "110", false),
                leg(DEBIT, "ROLE:DEBIT", "CHARGE", "150", true), leg(CREDIT, "PL:" + PL_FEES, "CHARGE", "150", false));
        rule(Events.CHARGE,
                leg(DEBIT, "ROLE:PAYER", "CHARGE", "150", true), leg(CREDIT, "PL:" + PL_FEES, "CHARGE", "150", false));
        rule(Events.LOAN_DISBURSE,
                leg(DEBIT, "ROLE:LOAN", "PRINCIPAL", "200", false), leg(CREDIT, "ROLE:SETTLEMENT", "PRINCIPAL", "200", false));
        rule(Events.LOAN_INSURANCE_PREMIUM,
                leg(DEBIT, "ROLE:SETTLEMENT", "PREMIUM", "210", true), leg(CREDIT, "INTERNAL:INSURANCE_PAYABLE", "PREMIUM", "210", false));
        rule(Events.LOAN_REPAYMENT,
                leg(DEBIT, "ROLE:SETTLEMENT", "INTEREST", "202", true), leg(CREDIT, "PL:" + PL_LOAN_INTEREST, "INTEREST", "202", false),
                leg(DEBIT, "ROLE:SETTLEMENT", "PRINCIPAL", "201", true), leg(CREDIT, "ROLE:LOAN", "PRINCIPAL", "201", false));
        rule(Events.DEPOSIT_PLACEMENT,
                leg(DEBIT, "ROLE:SETTLEMENT", "PRINCIPAL", "300", true), leg(CREDIT, "ROLE:DEPOSIT", "PRINCIPAL", "300", false));
        rule(Events.DEPOSIT_INTEREST,
                leg(DEBIT, "PL:" + PL_DEPOSIT_INTEREST, "INTEREST", "301", false), leg(CREDIT, "ROLE:DEPOSIT", "INTEREST", "301", false));
        rule(Events.DEPOSIT_REPAYMENT,
                leg(DEBIT, "ROLE:DEPOSIT", "PRINCIPAL", "302", false), leg(CREDIT, "ROLE:SETTLEMENT", "PRINCIPAL", "302", false));
        rule(Events.ACCOUNT_CREDIT_INTEREST,
                leg(DEBIT, "PL:" + PL_ACCOUNT_INTEREST, "INTEREST", "400", false), leg(CREDIT, "ROLE:CUSTOMER", "INTEREST", "400", false));
    }

    private void code(String c, String d, String dr, String cr) { codes.save(new TransactionCode(c, d, dr, cr)); }

    private void map(GlMapping.SourceType t, String key, String line, String debitLine) {
        mappings.save(new GlMapping(t, key, line, debitLine));
    }

    private static AccountingService.RuleLeg leg(Side side, String target, String amountType, String code, boolean funds) {
        return new AccountingService.RuleLeg(side, target, amountType, code, funds);
    }

    private void rule(String eventType, AccountingService.RuleLeg... legs) {
        accounting.defineRules(eventType, new ArrayList<>(List.of(legs)));
    }
}
