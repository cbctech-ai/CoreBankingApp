package com.corebank.mfi;

import com.corebank.arrangement.Arrangement;
import com.corebank.arrangement.ArrangementService;
import com.corebank.product.ProductLine;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * RBI microfinance checks for one borrower and a proposed loan:
 * household income cap, repayment-to-income ratio (all the household's loan repayments, this loan included),
 * number of microfinance lenders and total microfinance debt.
 */
@Service
@Transactional(readOnly = true)
public class MfiRulesService {

    private final MfiSetupService setup;
    private final ArrangementService arrangements;

    public MfiRulesService(MfiSetupService setup, ArrangementService arrangements) {
        this.setup = setup;
        this.arrangements = arrangements;
    }

    public record Assessment(String customerId, BigDecimal loanAmount, BigDecimal annualHouseholdIncome,
                             BigDecimal monthlyHouseholdIncome, BigDecimal existingMonthlyRepayments,
                             BigDecimal newMonthlyInstalment, BigDecimal repaymentToIncomePct, int lenders,
                             BigDecimal totalIndebtedness, List<String> failures) {
        public boolean passed() { return failures.isEmpty(); }
    }

    public Assessment assess(GroupMember m, BigDecimal amount, BigDecimal newMonthlyInstalment) {
        MfiParameters p = setup.parameters();
        List<String> fail = new ArrayList<>();
        String who = "Customer " + m.getCustomerId() + ": ";

        BigDecimal ownMonthly = BigDecimal.ZERO, ownOutstanding = BigDecimal.ZERO;
        boolean ownLoans = false;
        for (Arrangement a : arrangements.list(m.getCustomerId())) {
            if (a.getLine() != ProductLine.LENDING || !a.isRunning()) continue;
            ownLoans = true;
            ownMonthly = ownMonthly.add(arrangements.monthlyRepayment(a.getArrangementId()));
            ownOutstanding = ownOutstanding.add(a.getOutstandingPrincipal());
        }
        BigDecimal existing = ownMonthly.add(m.getMonthlyExternalObligations());
        BigDecimal income = m.getAnnualHouseholdIncome();
        BigDecimal monthlyIncome = m.monthlyHouseholdIncome();
        BigDecimal ratio = null;

        if (income == null) {
            fail.add(who + "household income has not been assessed");
        } else {
            if (positive(p.getMaxHouseholdIncome()) && income.compareTo(p.getMaxHouseholdIncome()) > 0) {
                fail.add(who + "annual household income " + income.toPlainString() + " is above the microfinance limit "
                        + p.getMaxHouseholdIncome().toPlainString());
            }
            ratio = existing.add(newMonthlyInstalment).multiply(BigDecimal.valueOf(100)).divide(monthlyIncome, 2, RoundingMode.HALF_UP);
            if (positive(p.getMaxRepaymentToIncomePct()) && ratio.compareTo(p.getMaxRepaymentToIncomePct()) > 0) {
                fail.add(who + "loan repayments would be " + ratio.toPlainString() + "% of monthly household income "
                        + monthlyIncome.toPlainString() + "; the limit is " + p.getMaxRepaymentToIncomePct().toPlainString() + "%");
            }
        }
        int lenders = m.getOtherLenders() + 1;
        if (p.getMaxLenders() > 0 && lenders > p.getMaxLenders()) {
            fail.add(who + "would have " + lenders + " microfinance lenders; the limit is " + p.getMaxLenders());
        }
        BigDecimal debt = m.getExternalOutstanding().add(ownOutstanding).add(amount);
        if (positive(p.getMaxIndebtedness()) && debt.compareTo(p.getMaxIndebtedness()) > 0) {
            fail.add(who + "total microfinance debt would be " + debt.toPlainString() + "; the limit is "
                    + p.getMaxIndebtedness().toPlainString());
        }
        return new Assessment(m.getCustomerId(), amount, income, monthlyIncome, existing, newMonthlyInstalment, ratio,
                lenders, debt, fail);
    }

    private static boolean positive(BigDecimal v) { return v != null && v.signum() > 0; }
}
