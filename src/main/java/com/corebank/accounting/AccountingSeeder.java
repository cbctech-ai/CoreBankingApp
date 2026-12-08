package com.corebank.accounting;

import com.corebank.ledger.LedgerEntry.Side;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.corebank.ledger.LedgerEntry.Side.CREDIT;
import static com.corebank.ledger.LedgerEntry.Side.DEBIT;

/** Starter accounting setup: transaction codes, P&L categories, chart of GL lines, GL mappings, event rules and FX rates. */
@Component
public class AccountingSeeder {

    public static final String PL_LOAN_INTEREST = "PL50000";
    public static final String PL_FEES = "PL51000";
    public static final String PL_ACCOUNT_INTEREST = "PL60000";
    public static final String PL_DEPOSIT_INTEREST = "PL61000";
    public static final String PL_FX = "PL52000";

    private final TransactionCodeRepository codes;
    private final PlCategoryRepository pl;
    private final GlLineRepository gl;
    private final GlMappingRepository mappings;
    private final AccountingService accounting;
    private final FxService fx;

    public AccountingSeeder(TransactionCodeRepository codes, PlCategoryRepository pl, GlLineRepository gl,
                            GlMappingRepository mappings, AccountingService accounting, FxService fx) {
        this.fx = fx;
        this.codes = codes;
        this.pl = pl;
        this.gl = gl;
        this.mappings = mappings;
        this.accounting = accounting;
    }

    /**
     * Adds whatever part of the starter setup is missing, so an existing database picks up new codes, lines and
     * rules after an upgrade. Rules you changed are kept unless they lack an amount type the built-in modules raise.
     */
    @Transactional
    public void seedIfEmpty() {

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
        code("120", "Cross-currency transfer", "Transfer out", "Transfer in");
        code("203", "Loan interest accrual", "Interest receivable", "Interest income accrued");
        code("303", "Deposit interest accrual", "Interest expense accrued", "Interest payable");
        code("401", "Credit interest accrual", "Interest expense accrued", "Interest payable");
        code("500", "Currency revaluation", "Revaluation", "Revaluation");
        code("105", "Centre meeting collection", "Collection cash", "Collected at centre meeting");

        plCat(PL_LOAN_INTEREST, "Interest income on loans", PlCategory.Type.INCOME);
        plCat(PL_FEES, "Fees and charges", PlCategory.Type.INCOME);
        plCat(PL_FX, "Foreign exchange revaluation", PlCategory.Type.INCOME);
        plCat(PL_ACCOUNT_INTEREST, "Credit interest on accounts", PlCategory.Type.EXPENSE);
        plCat(PL_DEPOSIT_INTEREST, "Interest on term deposits", PlCategory.Type.EXPENSE);

        line(new GlLine("GL1000", "Cash", GlLine.Type.ASSET, 10));
        line(new GlLine("GL1100", "Loans to customers", GlLine.Type.ASSET, 20));
        line(new GlLine("GL1150", "Overdrawn accounts", GlLine.Type.ASSET, 30));
        line(new GlLine("GL1200", "Accrued interest receivable", GlLine.Type.ASSET, 25));
        line(new GlLine("GL1900", "Suspense", GlLine.Type.ASSET, 90));
        line(new GlLine("GL1950", "Currency position", GlLine.Type.ASSET, 95));
        line(new GlLine("GL2000", "Current accounts", GlLine.Type.LIABILITY, 100));
        line(new GlLine("GL2100", "Savings accounts", GlLine.Type.LIABILITY, 110));
        line(new GlLine("GL2200", "Term deposits", GlLine.Type.LIABILITY, 120));
        line(new GlLine("GL2500", "Insurance premiums payable", GlLine.Type.LIABILITY, 150));
        line(new GlLine("GL2600", "Accrued interest payable", GlLine.Type.LIABILITY, 160));
        line(new GlLine("GL3000", "Share capital and reserves", GlLine.Type.EQUITY, 200));
        line(new GlLine("GL4000", "Interest income", GlLine.Type.INCOME, 300));
        line(new GlLine("GL4100", "Fee and commission income", GlLine.Type.INCOME, 310));
        line(new GlLine("GL4200", "Foreign exchange results", GlLine.Type.INCOME, 320));
        line(new GlLine("GL5000", "Interest expense", GlLine.Type.EXPENSE, 400));

        map(GlMapping.SourceType.ACCOUNT_CATEGORY, "CURRENT", "GL2000", "GL1150");
        map(GlMapping.SourceType.ACCOUNT_CATEGORY, "SAVINGS", "GL2100", "GL1150");
        map(GlMapping.SourceType.ACCOUNT_CATEGORY, "LOAN", "GL1100", null);
        map(GlMapping.SourceType.ACCOUNT_CATEGORY, "DEPOSIT", "GL2200", null);
        map(GlMapping.SourceType.INTERNAL_CODE, "CASH", "GL1000", null);
        map(GlMapping.SourceType.INTERNAL_CODE, "INSURANCE_PAYABLE", "GL2500", null);
        map(GlMapping.SourceType.INTERNAL_CODE, "SUSPENSE", "GL1900", null);
        map(GlMapping.SourceType.INTERNAL_CODE, "INTEREST_RECEIVABLE", "GL1200", null);
        map(GlMapping.SourceType.INTERNAL_CODE, "INTEREST_PAYABLE", "GL2600", null);
        map(GlMapping.SourceType.INTERNAL_CODE, "POSITION", "GL1950", null);
        map(GlMapping.SourceType.PL_CATEGORY, PL_FX, "GL4200", null);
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
                leg(DEBIT, "ROLE:SETTLEMENT", "ACCRUED_INTEREST", "202", true), leg(CREDIT, "INTERNAL:INTEREST_RECEIVABLE", "ACCRUED_INTEREST", "202", false),
                leg(DEBIT, "ROLE:SETTLEMENT", "INTEREST", "202", true), leg(CREDIT, "PL:" + PL_LOAN_INTEREST, "INTEREST", "202", false),
                leg(DEBIT, "ROLE:SETTLEMENT", "PRINCIPAL", "201", true), leg(CREDIT, "ROLE:LOAN", "PRINCIPAL", "201", false));
        rule(Events.DEPOSIT_PLACEMENT,
                leg(DEBIT, "ROLE:SETTLEMENT", "PRINCIPAL", "300", true), leg(CREDIT, "ROLE:DEPOSIT", "PRINCIPAL", "300", false));
        rule(Events.DEPOSIT_INTEREST,
                leg(DEBIT, "INTERNAL:INTEREST_PAYABLE", "ACCRUED_INTEREST", "301", false), leg(CREDIT, "ROLE:DEPOSIT", "ACCRUED_INTEREST", "301", false),
                leg(DEBIT, "PL:" + PL_DEPOSIT_INTEREST, "INTEREST", "301", false), leg(CREDIT, "ROLE:DEPOSIT", "INTEREST", "301", false));
        rule(Events.DEPOSIT_REPAYMENT,
                leg(DEBIT, "ROLE:DEPOSIT", "PRINCIPAL", "302", false), leg(CREDIT, "ROLE:SETTLEMENT", "PRINCIPAL", "302", false));
        rule(Events.ACCOUNT_CREDIT_INTEREST,
                leg(DEBIT, "INTERNAL:INTEREST_PAYABLE", "ACCRUED_INTEREST", "400", false), leg(CREDIT, "ROLE:CUSTOMER", "ACCRUED_INTEREST", "400", false),
                leg(DEBIT, "PL:" + PL_ACCOUNT_INTEREST, "INTEREST", "400", false), leg(CREDIT, "ROLE:CUSTOMER", "INTEREST", "400", false));
        rule(Events.LOAN_INTEREST_ACCRUAL,
                leg(DEBIT, "INTERNAL:INTEREST_RECEIVABLE", "ACCRUAL", "203", false), leg(CREDIT, "PL:" + PL_LOAN_INTEREST, "ACCRUAL", "203", false),
                leg(DEBIT, "PL:" + PL_LOAN_INTEREST, "RELEASE", "203", false), leg(CREDIT, "INTERNAL:INTEREST_RECEIVABLE", "RELEASE", "203", false));
        rule(Events.DEPOSIT_INTEREST_ACCRUAL,
                leg(DEBIT, "PL:" + PL_DEPOSIT_INTEREST, "ACCRUAL", "303", false), leg(CREDIT, "INTERNAL:INTEREST_PAYABLE", "ACCRUAL", "303", false),
                leg(DEBIT, "INTERNAL:INTEREST_PAYABLE", "RELEASE", "303", false), leg(CREDIT, "PL:" + PL_DEPOSIT_INTEREST, "RELEASE", "303", false));
        rule(Events.ACCOUNT_INTEREST_ACCRUAL,
                leg(DEBIT, "PL:" + PL_ACCOUNT_INTEREST, "ACCRUAL", "401", false), leg(CREDIT, "INTERNAL:INTEREST_PAYABLE", "ACCRUAL", "401", false),
                leg(DEBIT, "INTERNAL:INTEREST_PAYABLE", "RELEASE", "401", false), leg(CREDIT, "PL:" + PL_ACCOUNT_INTEREST, "RELEASE", "401", false));
        rule(Events.FX_TRANSFER,
                leg(DEBIT, "ROLE:DEBIT", "PRINCIPAL", "120", true), leg(CREDIT, "INTERNAL:POSITION", "PRINCIPAL", "120", false),
                leg(DEBIT, "INTERNAL:POSITION", "CONVERTED", "120", false), leg(CREDIT, "ROLE:CREDIT", "CONVERTED", "120", false),
                leg(DEBIT, "ROLE:DEBIT", "CHARGE", "150", true), leg(CREDIT, "PL:" + PL_FEES, "CHARGE", "150", false));
        rule(Events.MFI_COLLECTION,
                leg(DEBIT, "INTERNAL:CASH", "PRINCIPAL", "105", false), leg(CREDIT, "ROLE:CUSTOMER", "PRINCIPAL", "105", false));
        rule(Events.FX_REVALUATION,
                leg(DEBIT, "INTERNAL:POSITION", "GAIN", "500", false), leg(CREDIT, "PL:" + PL_FX, "GAIN", "500", false),
                leg(DEBIT, "PL:" + PL_FX, "LOSS", "500", false), leg(CREDIT, "INTERNAL:POSITION", "LOSS", "500", false));

        if (fx.count() == 0) {
            fx.setRate("EUR", null, new BigDecimal("1.08"), new BigDecimal("0.5"), "SYSTEM");
            fx.setRate("GBP", null, new BigDecimal("1.27"), new BigDecimal("0.5"), "SYSTEM");
        }
    }

    private void code(String c, String d, String dr, String cr) {
        if (!codes.existsById(c)) codes.save(new TransactionCode(c, d, dr, cr));
    }

    private void plCat(String c, String d, PlCategory.Type t) {
        if (!pl.existsById(c)) pl.save(new PlCategory(c, d, t));
    }

    private void line(GlLine l) {
        if (!gl.existsById(l.getId())) gl.save(l);
    }

    private void map(GlMapping.SourceType t, String key, String line, String debitLine) {
        if (mappings.findBySourceTypeAndSourceKey(t, key).isEmpty()) mappings.save(new GlMapping(t, key, line, debitLine));
    }

    private static AccountingService.RuleLeg leg(Side side, String target, String amountType, String code, boolean funds) {
        return new AccountingService.RuleLeg(side, target, amountType, code, funds);
    }

    /** Defines the default rule unless one exists that already books every amount type of the default. */
    private void rule(String eventType, AccountingService.RuleLeg... legs) {
        Set<String> have = new HashSet<>();
        accounting.listRules().stream().filter(r -> r.getEventType().equals(eventType)).forEach(r -> have.add(r.getAmountType()));
        Set<String> need = new HashSet<>();
        for (AccountingService.RuleLeg l : legs) need.add(l.amountType());
        if (have.containsAll(need)) return;
        accounting.defineRules(eventType, new ArrayList<>(List.of(legs)));
    }
}
