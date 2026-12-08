package com.corebank.arrangement;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds a repayment schedule. Interest per period is the opening principal times the annual rate divided by the
 * number of periods in a year (12 monthly, 26 fortnightly, 52 weekly).
 * ANNUITY: equal instalments. LINEAR: equal principal. BULLET: interest each period, principal at the end.
 */
public final class ScheduleCalculator {

    public enum Type { ANNUITY, LINEAR, BULLET }

    /** How often instalments fall due. Weekly and fortnightly schedules keep the same weekday (the meeting day). */
    public enum Frequency {
        MONTHLY(12), FORTNIGHTLY(26), WEEKLY(52);

        private final int periodsPerYear;

        Frequency(int periodsPerYear) { this.periodsPerYear = periodsPerYear; }

        public int periodsPerYear() { return periodsPerYear; }

        /** Due date of the n-th instalment (n from 0) when the first one falls due on {@code first}. */
        public LocalDate nth(LocalDate first, int n) {
            return switch (this) {
                case MONTHLY -> first.plusMonths(n);
                case FORTNIGHTLY -> first.plusDays(14L * n);
                case WEEKLY -> first.plusWeeks(n);
            };
        }

        /** The date one period after {@code d}. */
        public LocalDate next(LocalDate d) { return nth(d, 1); }

        /** Number of instalments that fit in a term of {@code months} months (at least 1). */
        public int instalmentsIn(int months) {
            return this == MONTHLY ? months : Math.max(1, Math.round(months * periodsPerYear / 12f));
        }

        /** An instalment amount expressed per month, for repayment-to-income checks. */
        public BigDecimal monthlyEquivalent(BigDecimal instalment) {
            return instalment.multiply(BigDecimal.valueOf(periodsPerYear)).divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
        }
    }

    private static final MathContext MC = MathContext.DECIMAL128;

    private ScheduleCalculator() {}

    /** Monthly schedule whose first instalment falls due one month after {@code fromDate}. */
    public static List<Installment> build(String arrangementId, BigDecimal principal, BigDecimal annualRatePct, int months,
                                          LocalDate fromDate, Type type, int firstNumber) {
        return build(arrangementId, principal, annualRatePct, months, Frequency.MONTHLY, type, firstNumber, i -> fromDate.plusMonths(i + 1));
    }

    /**
     * @param count       number of instalments
     * @param firstDue    due date of the first instalment; the others follow at the frequency
     * @param firstNumber number given to the first instalment (1 for a new loan, higher when rescheduling)
     */
    public static List<Installment> build(String arrangementId, BigDecimal principal, BigDecimal annualRatePct, int count,
                                          LocalDate firstDue, Frequency frequency, Type type, int firstNumber) {
        return build(arrangementId, principal, annualRatePct, count, frequency, type, firstNumber, i -> frequency.nth(firstDue, i));
    }

    private static List<Installment> build(String arrangementId, BigDecimal principal, BigDecimal annualRatePct, int count,
                                           Frequency frequency, Type type, int firstNumber,
                                           java.util.function.IntFunction<LocalDate> dueDate) {
        BigDecimal periodRate = annualRatePct.divide(BigDecimal.valueOf(100L * frequency.periodsPerYear()), MC);
        BigDecimal annuity = null;
        if (type == Type.ANNUITY) {
            if (periodRate.signum() == 0) {
                annuity = principal.divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP);
            } else {
                BigDecimal factor = BigDecimal.ONE.add(periodRate).pow(-count, MC);
                annuity = principal.multiply(periodRate, MC)
                        .divide(BigDecimal.ONE.subtract(factor), MC)
                        .setScale(2, RoundingMode.HALF_UP);
            }
        }
        BigDecimal linearPrincipal = principal.divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP);

        List<Installment> out = new ArrayList<>();
        BigDecimal remaining = principal;
        for (int i = 1; i <= count; i++) {
            BigDecimal interest = remaining.multiply(periodRate, MC).setScale(2, RoundingMode.HALF_UP);
            BigDecimal principalPart = switch (type) {
                case ANNUITY -> i == count ? remaining : annuity.subtract(interest).min(remaining).max(BigDecimal.ZERO);
                case LINEAR -> i == count ? remaining : linearPrincipal.min(remaining);
                case BULLET -> i == count ? remaining : BigDecimal.ZERO;
            };
            remaining = remaining.subtract(principalPart);
            out.add(new Installment(arrangementId, firstNumber + i - 1, dueDate.apply(i - 1), principalPart, interest, remaining));
        }
        return out;
    }
}
