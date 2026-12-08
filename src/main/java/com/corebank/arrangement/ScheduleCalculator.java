package com.corebank.arrangement;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds a monthly repayment schedule. Interest per month is the opening principal times rate/12.
 * ANNUITY: equal instalments. LINEAR: equal principal. BULLET: interest monthly, principal at the end.
 */
public final class ScheduleCalculator {

    public enum Type { ANNUITY, LINEAR, BULLET }

    private static final MathContext MC = MathContext.DECIMAL128;

    private ScheduleCalculator() {}

    /**
     * @param firstNumber number given to the first instalment (1 for a new loan, higher when rescheduling)
     * @param fromDate    instalment i falls due i months after this date
     */
    public static List<Installment> build(String arrangementId, BigDecimal principal, BigDecimal annualRatePct, int months,
                                          LocalDate fromDate, Type type, int firstNumber) {
        BigDecimal monthlyRate = annualRatePct.divide(BigDecimal.valueOf(1200), MC);
        BigDecimal annuity = null;
        if (type == Type.ANNUITY) {
            if (monthlyRate.signum() == 0) {
                annuity = principal.divide(BigDecimal.valueOf(months), 2, RoundingMode.HALF_UP);
            } else {
                BigDecimal factor = BigDecimal.ONE.add(monthlyRate).pow(-months, MC);
                annuity = principal.multiply(monthlyRate, MC)
                        .divide(BigDecimal.ONE.subtract(factor), MC)
                        .setScale(2, RoundingMode.HALF_UP);
            }
        }
        BigDecimal linearPrincipal = principal.divide(BigDecimal.valueOf(months), 2, RoundingMode.HALF_UP);

        List<Installment> out = new ArrayList<>();
        BigDecimal remaining = principal;
        for (int i = 1; i <= months; i++) {
            BigDecimal interest = remaining.multiply(monthlyRate, MC).setScale(2, RoundingMode.HALF_UP);
            BigDecimal principalPart = switch (type) {
                case ANNUITY -> i == months ? remaining : annuity.subtract(interest).min(remaining).max(BigDecimal.ZERO);
                case LINEAR -> i == months ? remaining : linearPrincipal.min(remaining);
                case BULLET -> i == months ? remaining : BigDecimal.ZERO;
            };
            remaining = remaining.subtract(principalPart);
            out.add(new Installment(arrangementId, firstNumber + i - 1, fromDate.plusMonths(i), principalPart, interest, remaining));
        }
        return out;
    }
}
