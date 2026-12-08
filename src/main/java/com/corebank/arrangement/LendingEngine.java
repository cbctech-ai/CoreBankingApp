package com.corebank.arrangement;

import com.corebank.account.Account;
import com.corebank.account.AccountCategory;
import com.corebank.account.AccountService;
import com.corebank.common.BankDateService;
import com.corebank.common.BusinessException;
import com.corebank.common.IdGenerator;
import com.corebank.common.RecordStatus;
import com.corebank.accounting.AccountingService;
import com.corebank.accounting.EventRequest;
import com.corebank.accounting.Events;
import com.corebank.product.Conditions;
import com.corebank.product.PropertyClass;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

/** LENDING line: disbursement, schedule, repayment, payoff, overdue handling, rate changes. */
@Service
@Transactional
public class LendingEngine {

    static final EnumSet<Installment.Status> UNPAID = EnumSet.of(Installment.Status.DUE, Installment.Status.OVERDUE);

    private final InstallmentRepository installments;
    private final AccountService accounts;
    private final AccountingService accounting;
    private final ChargeService charges;
    private final IdGenerator ids;
    private final BankDateService dates;
    private final ConditionService conditions;

    public LendingEngine(InstallmentRepository installments, AccountService accounts, AccountingService accounting,
                         ChargeService charges, IdGenerator ids, BankDateService dates, ConditionService conditions) {
        this.conditions = conditions;
        this.installments = installments;
        this.accounts = accounts;
        this.accounting = accounting;
        this.charges = charges;
        this.ids = ids;
        this.dates = dates;
    }

    /** Checks the loan insurance condition against the loan amount. */
    public static void validateInsurance(Conditions ins, BigDecimal principal) {
        if (ins == null) return;
        if (!ins.bool("insured")) {
            if (ins.text("reason") == null) {
                throw BusinessException.badRequest("Loan insurance: give a reason when the loan is not insured");
            }
            return;
        }
        if (!ins.bool("lifeCover") && !ins.bool("disabilityCover")) {
            throw BusinessException.badRequest("Loan insurance: choose life cover, disability cover, or both");
        }
        if (ins.text("provider") == null) throw BusinessException.badRequest("Loan insurance: provider is required");
        cover("Life", ins.bool("lifeCover"), ins.decimal("lifeCoverAmount"), principal);
        cover("Disability", ins.bool("disabilityCover"), ins.decimal("disabilityCoverAmount"), principal);
    }

    private static void cover(String name, boolean flag, BigDecimal amount, BigDecimal principal) {
        if (!flag) return;
        if (amount == null || amount.signum() <= 0) {
            throw BusinessException.badRequest("Loan insurance: " + name + " cover amount is required");
        }
        if (amount.compareTo(principal) > 0) {
            throw BusinessException.badRequest("Loan insurance: " + name + " cover amount cannot exceed the loan amount");
        }
    }

    /** Insurance type derived from the cover flags when not given. */
    public static String insuranceType(Conditions ins) {
        if (ins.text("insuranceType") != null) return ins.text("insuranceType");
        return ins.bool("lifeCover") && ins.bool("disabilityCover") ? "LIFE_AND_DISABILITY"
                : ins.bool("lifeCover") ? "LIFE" : "DISABILITY";
    }

    public String onNew(Arrangement arr, ConditionSet conds, String authoriser) {
        LocalDate today = dates.today();
        BigDecimal principal = arr.getAmount();
        Account loanAcc = accounts.openForArrangement(arr.getCustomerId(), AccountCategory.LOAN, arr.getCurrency(),
                arr.getProductId() + " " + arr.getArrangementId(), arr.getGroupId(), authoriser);
        arr.setAccountNumber(loanAcc.getAccountNumber());
        arr.setStartDate(today);
        arr.setOutstandingPrincipal(principal);
        arr.setState(ArrangementState.ACTIVE);

        Conditions sc = conds.first(PropertyClass.PAYMENT_SCHEDULE);
        boolean plainMonthly = frequency(conds) == ScheduleCalculator.Frequency.MONTHLY && (sc == null || sc.date("firstDueDate") == null);
        List<Installment> schedule = plainMonthly
                ? ScheduleCalculator.build(arr.getArrangementId(), principal, rate(conds), instalments(conds, arr.getTermMonths()),
                        today, scheduleType(conds), 1)
                : ScheduleCalculator.build(arr.getArrangementId(), principal, rate(conds), instalments(conds, arr.getTermMonths()),
                        firstDue(conds, today), frequency(conds), scheduleType(conds), 1);
        arr.setMaturityDate(schedule.get(schedule.size() - 1).getDueDate());
        installments.saveAll(schedule);

        String ref = arr.getArrangementId();
        accounting.raise(EventRequest.of(Events.LOAN_DISBURSE, arr.getCurrency()).source(ref).narrative("Loan disbursement " + ref)
                .role("LOAN", loanAcc.getAccountNumber()).role("SETTLEMENT", arr.getSettlementAccount())
                .amount("PRINCIPAL", principal).build());

        BigDecimal fees = charges.post(arr, conds, "NEW", principal, arr.getSettlementAccount(), ref, true);

        BigDecimal premium = BigDecimal.ZERO;
        Conditions ins = conds.first(PropertyClass.INSURANCE);
        if (ins != null && ins.bool("insured")) {
            premium = ins.decimal("premiumAmount") != null ? ins.decimal("premiumAmount")
                    : principal.multiply(ins.decimalOrZero("premiumRate")).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            if (premium.signum() > 0) {
                accounting.raise(EventRequest.of(Events.LOAN_INSURANCE_PREMIUM, arr.getCurrency()).source(ref)
                        .narrative("Loan insurance premium " + ins.text("provider"))
                        .role("SETTLEMENT", arr.getSettlementAccount()).amount("PREMIUM", premium).build());
            }
        }
        return "Disbursed " + principal + " to " + arr.getSettlementAccount() + ", loan account " + loanAcc.getAccountNumber()
                + ", charges " + fees + ", insurance premium " + premium;
    }

    public static BigDecimal rate(ConditionSet conds) {
        Conditions c = conds.first(PropertyClass.INTEREST);
        return c == null ? BigDecimal.ZERO : c.decimalOrZero("rate");
    }

    public static ScheduleCalculator.Type scheduleType(ConditionSet conds) {
        Conditions c = conds.first(PropertyClass.PAYMENT_SCHEDULE);
        return c == null || c.text("repaymentType") == null ? ScheduleCalculator.Type.ANNUITY
                : ScheduleCalculator.Type.valueOf(c.text("repaymentType"));
    }

    public static ScheduleCalculator.Frequency frequency(ConditionSet conds) {
        Conditions c = conds.first(PropertyClass.PAYMENT_SCHEDULE);
        return c == null || c.text("frequency") == null ? ScheduleCalculator.Frequency.MONTHLY
                : ScheduleCalculator.Frequency.valueOf(c.text("frequency"));
    }

    /** Number of instalments: the schedule's "instalments" if set, otherwise as many periods as fit in the term. */
    static int instalments(ConditionSet conds, int termMonths) {
        Conditions c = conds.first(PropertyClass.PAYMENT_SCHEDULE);
        Integer n = c == null ? null : c.integer("instalments");
        return n != null ? n : frequency(conds).instalmentsIn(termMonths);
    }

    /** First due date: the schedule's "firstDueDate" if set (it must be after today), otherwise one period from today. */
    static LocalDate firstDue(ConditionSet conds, LocalDate today) {
        Conditions c = conds.first(PropertyClass.PAYMENT_SCHEDULE);
        LocalDate d = c == null ? null : c.date("firstDueDate");
        if (d == null) return frequency(conds).next(today);
        if (!d.isAfter(today)) throw BusinessException.badRequest("First due date " + d + " must be after today " + today);
        return d;
    }

    /** Pays instalments already due, oldest first, interest before principal. No amount = everything due. */
    public RepaymentResult repay(Arrangement arr, BigDecimal amount) {
        List<Installment> due = dueInstallments(arr.getArrangementId(), dates.today());
        BigDecimal totalDue = sum(due);
        if (totalDue.signum() == 0) throw BusinessException.badRequest("Nothing is due on " + arr.getArrangementId());
        BigDecimal pay = amount == null ? totalDue : amount;
        if (pay.signum() <= 0) throw BusinessException.badRequest("Repayment amount must be positive");
        if (pay.compareTo(totalDue) > 0) {
            throw BusinessException.badRequest("Amount " + pay + " exceeds the amount due " + totalDue + "; use PAYOFF to settle early");
        }
        return apply(arr, due, pay, "REP");
    }

    public BigDecimal amountDue(Arrangement arr) {
        return sum(dueInstallments(arr.getArrangementId(), dates.today()));
    }

    /** Early settlement: everything due, plus remaining principal (future interest waived), plus PAYOFF charges. */
    public RepaymentResult payoff(Arrangement arr, ConditionSet conds) {
        LocalDate today = dates.today();
        List<Installment> all = installments.findByArrangementIdAndStatusInOrderByNumberAsc(arr.getArrangementId(), UNPAID);
        BigDecimal release = BigDecimal.ZERO;
        for (Installment i : all) {
            if (i.getDueDate().isAfter(today)) {
                // Future interest is waived: take back what was already accrued on it
                release = release.add(i.accruedUnpaid());
                i.setInterestPaid(i.getInterestDue());
                i.setInterestAccrued(i.getInterestDue());
            }
        }
        bookAccrual(arr, BigDecimal.ZERO, release, "payoff waiver");
        BigDecimal outstandingBefore = arr.getOutstandingPrincipal();
        RepaymentResult r = apply(arr, all, sum(all), "PAYOFF");
        BigDecimal fees = charges.post(arr, conds, "PAYOFF", outstandingBefore, arr.getSettlementAccount(),
                arr.getArrangementId(), true);
        return new RepaymentResult(r.reference(), r.principalPaid(), r.interestPaid(), fees, r.outstandingPrincipal(), r.state());
    }

    /**
     * Close of business: collect what is due from the settlement account as far as funds allow (unless the payment
     * schedule says autoCollect false, as microfinance loans repaid at centre meetings do), then flag anything
     * unpaid as overdue.
     */
    public List<String> processDue(LocalDate date, java.util.function.Function<String, Arrangement> loader) {
        List<String> touched = new ArrayList<>();
        List<Installment> due = installments.findByStatusInAndDueDateLessThanEqualOrderByArrangementIdAscNumberAsc(UNPAID, date);
        for (String id : due.stream().map(Installment::getArrangementId).distinct().toList()) {
            Arrangement arr = loader.apply(id);
            if (arr.getRecordStatus() != RecordStatus.LIVE || !arr.isRunning()) continue;
            List<Installment> mine = due.stream().filter(i -> i.getArrangementId().equals(id)).toList();
            BigDecimal owed = sum(mine);
            Conditions sc = conditions.onDate(id, date).first(PropertyClass.PAYMENT_SCHEDULE);
            boolean auto = sc == null || !"false".equals(sc.text("autoCollect"));
            BigDecimal available = auto ? accounts.get(arr.getSettlementAccount()).available().max(BigDecimal.ZERO) : BigDecimal.ZERO;
            BigDecimal pay = owed.min(available);
            if (pay.signum() > 0) apply(arr, mine, pay, "AUTO");
            for (Installment i : mine) {
                if (i.getStatus() != Installment.Status.PAID) i.setStatus(Installment.Status.OVERDUE);
            }
            if (mine.stream().anyMatch(i -> i.getStatus() == Installment.Status.OVERDUE)) arr.setState(ArrangementState.OVERDUE);
            touched.add(id + (pay.signum() > 0 ? " collected " + pay : auto ? " nothing collected" : " overdue, collected at meetings only"));
        }
        return touched;
    }

    /** New interest rate: rebuilds the instalments that are not yet due from the remaining principal. */
    public String reschedule(Arrangement arr, ConditionSet conds) {
        LocalDate today = dates.today();
        List<Installment> unpaid = installments.findByArrangementIdAndStatusInOrderByNumberAsc(arr.getArrangementId(), UNPAID);
        List<Installment> future = unpaid.stream().filter(i -> i.getDueDate().isAfter(today)).toList();
        if (future.isEmpty()) return "No future instalments to reschedule";
        if (future.stream().anyMatch(i -> i.getPrincipalPaid().signum() > 0 || i.getInterestPaid().signum() > 0)) {
            throw BusinessException.badRequest("A future instalment is partly paid; cannot reschedule");
        }
        BigDecimal pastDuePrincipal = unpaid.stream().filter(i -> !i.getDueDate().isAfter(today))
                .map(Installment::principalOutstanding).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal remaining = arr.getOutstandingPrincipal().subtract(pastDuePrincipal);
        int first = future.get(0).getNumber();
        LocalDate firstDue = future.get(0).getDueDate();
        BigDecimal carried = future.stream().map(Installment::getInterestAccrued).reduce(BigDecimal.ZERO, BigDecimal::add);
        installments.deleteAll(future);
        installments.flush();
        List<Installment> rebuilt = ScheduleCalculator.build(arr.getArrangementId(), remaining, rate(conds), future.size(), firstDue,
                frequency(conds), scheduleType(conds), first);
        // Interest accrued on the current period so far stays booked; the next accrual adjusts it to the new rate
        if (!rebuilt.isEmpty()) rebuilt.get(0).setInterestAccrued(carried);
        installments.saveAll(rebuilt);
        return "Rescheduled " + future.size() + " instalments at " + rate(conds) + "%";
    }

    /**
     * Daily accrual for close of business: each instalment's interest is spread evenly over the days of its period, so
     * that by its due date the whole interest is in interest receivable. Books only the change since the last run
     * (a release if a rate cut lowered it).
     */
    public BigDecimal accrue(Arrangement arr, LocalDate date) {
        List<Installment> all = installments.findByArrangementIdOrderByNumberAsc(arr.getArrangementId());
        BigDecimal accrual = BigDecimal.ZERO, release = BigDecimal.ZERO;
        LocalDate periodStart = arr.getStartDate();
        for (Installment i : all) {
            LocalDate start = periodStart;
            periodStart = i.getDueDate();
            if (i.getStatus() == Installment.Status.PAID || date.isBefore(start)) continue;
            long periodDays = Math.max(1, i.getDueDate().toEpochDay() - start.toEpochDay());
            long elapsed = Math.min(periodDays, date.toEpochDay() - start.toEpochDay() + 1);
            BigDecimal target = i.getInterestDue().multiply(BigDecimal.valueOf(elapsed))
                    .divide(BigDecimal.valueOf(periodDays), 2, RoundingMode.HALF_UP);
            BigDecimal delta = target.subtract(i.getInterestAccrued());
            if (delta.signum() > 0) accrual = accrual.add(delta); else release = release.add(delta.negate());
            i.setInterestAccrued(target);
        }
        bookAccrual(arr, accrual, release, "accrual " + date);
        return accrual.subtract(release);
    }

    private void bookAccrual(Arrangement arr, BigDecimal accrual, BigDecimal release, String what) {
        accounting.raise(EventRequest.of(Events.LOAN_INTEREST_ACCRUAL, arr.getCurrency()).source(arr.getArrangementId())
                .narrative("Loan interest " + what + " " + arr.getArrangementId())
                .amount("ACCRUAL", accrual).amount("RELEASE", release).build());
    }

    /** Interest accrued and not yet received on this loan. */
    public BigDecimal accruedInterest(String arrangementId) {
        return installments.findByArrangementIdOrderByNumberAsc(arrangementId).stream()
                .map(Installment::accruedUnpaid).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private RepaymentResult apply(Arrangement arr, List<Installment> targets, BigDecimal amount, String tag) {
        BigDecimal remaining = amount, principalPaid = BigDecimal.ZERO, interestPaid = BigDecimal.ZERO, fromAccrual = BigDecimal.ZERO;
        LocalDate today = dates.today();
        for (Installment i : targets) {
            if (remaining.signum() <= 0) break;
            BigDecimal interest = i.interestOutstanding().min(remaining);
            fromAccrual = fromAccrual.add(interest.min(i.accruedUnpaid()));
            i.setInterestPaid(i.getInterestPaid().add(interest));
            remaining = remaining.subtract(interest);
            interestPaid = interestPaid.add(interest);
            BigDecimal principal = i.principalOutstanding().min(remaining);
            i.setPrincipalPaid(i.getPrincipalPaid().add(principal));
            remaining = remaining.subtract(principal);
            principalPaid = principalPaid.add(principal);
            if (i.outstanding().signum() == 0) {
                i.setStatus(Installment.Status.PAID);
                i.setPaidDate(today);
            }
        }
        String ref = arr.getArrangementId() + "-" + tag + ids.next("PAY_" + arr.getArrangementId(), 1);
        accounting.raise(EventRequest.of(Events.LOAN_REPAYMENT, arr.getCurrency()).source(arr.getArrangementId())
                .narrative("Loan repayment " + arr.getArrangementId() + " " + tag)
                .role("SETTLEMENT", arr.getSettlementAccount()).role("LOAN", arr.getAccountNumber())
                .amount("PRINCIPAL", principalPaid).amount("ACCRUED_INTEREST", fromAccrual)
                .amount("INTEREST", interestPaid.subtract(fromAccrual)).build());
        arr.setOutstandingPrincipal(arr.getOutstandingPrincipal().subtract(principalPaid));

        List<Installment> stillUnpaid = installments.findByArrangementIdAndStatusInOrderByNumberAsc(arr.getArrangementId(), UNPAID)
                .stream().filter(i -> i.getStatus() != Installment.Status.PAID).toList();
        if (arr.getOutstandingPrincipal().signum() == 0 && stillUnpaid.isEmpty()) {
            arr.setState(ArrangementState.SETTLED);
            arr.setRecordStatus(RecordStatus.CLOSED);
            accounts.close(arr.getAccountNumber());
        } else if (stillUnpaid.stream().noneMatch(i -> !i.getDueDate().isAfter(today))) {
            arr.setState(ArrangementState.ACTIVE);
        }
        return new RepaymentResult(ref, principalPaid, interestPaid, BigDecimal.ZERO, arr.getOutstandingPrincipal(), arr.getState());
    }

    private List<Installment> dueInstallments(String id, LocalDate today) {
        return installments.findByArrangementIdAndStatusInOrderByNumberAsc(id, UNPAID).stream()
                .filter(i -> !i.getDueDate().isAfter(today)).toList();
    }

    private static BigDecimal sum(List<Installment> l) {
        return l.stream().map(Installment::outstanding).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public record RepaymentResult(String reference, BigDecimal principalPaid, BigDecimal interestPaid, BigDecimal charges,
                                  BigDecimal outstandingPrincipal, ArrangementState state) {
        @Override
        public String toString() {
            return "Paid principal " + principalPaid + ", interest " + interestPaid
                    + (charges.signum() > 0 ? ", charges " + charges : "") + "; outstanding " + outstandingPrincipal
                    + " (" + reference + ")";
        }
    }
}
