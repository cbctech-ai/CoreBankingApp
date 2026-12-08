package com.corebank.arrangement;

import com.corebank.account.Account;
import com.corebank.account.AccountCategory;
import com.corebank.account.AccountService;
import com.corebank.common.BankDateService;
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
import java.util.List;

/** DEPOSITS line: term deposits funded from the settlement account and paid back with interest. */
@Service
@Transactional
public class DepositsEngine {

    private final AccountService accounts;
    private final AccountingService accounting;
    private final ChargeService charges;
    private final BankDateService dates;

    public DepositsEngine(AccountService accounts, AccountingService accounting, ChargeService charges, BankDateService dates) {
        this.accounts = accounts;
        this.accounting = accounting;
        this.charges = charges;
        this.dates = dates;
    }

    public String onNew(Arrangement arr, ConditionSet conds, String authoriser) {
        LocalDate today = dates.today();
        Account dep = accounts.openForArrangement(arr.getCustomerId(), AccountCategory.DEPOSIT, arr.getCurrency(),
                arr.getProductId() + " " + arr.getArrangementId(), arr.getGroupId(), authoriser);
        arr.setAccountNumber(dep.getAccountNumber());
        arr.setStartDate(today);
        arr.setMaturityDate(today.plusMonths(arr.getTermMonths()));
        arr.setOutstandingPrincipal(arr.getAmount());
        arr.setState(ArrangementState.ACTIVE);
        accounting.raise(EventRequest.of(Events.DEPOSIT_PLACEMENT, arr.getCurrency()).source(arr.getArrangementId())
                .narrative("Deposit placement " + arr.getArrangementId())
                .role("SETTLEMENT", arr.getSettlementAccount()).role("DEPOSIT", dep.getAccountNumber())
                .amount("PRINCIPAL", arr.getAmount()).build());
        BigDecimal fees = charges.post(arr, conds, "NEW", arr.getAmount(), arr.getSettlementAccount(), arr.getArrangementId(), true);
        return "Deposit " + arr.getAmount() + " placed in " + dep.getAccountNumber() + " until " + arr.getMaturityDate()
                + ", expected interest " + interest(arr, conds, arr.getMaturityDate()) + (fees.signum() > 0 ? ", charges " + fees : "");
    }

    /** Simple interest from start date to the given date, on the deposit amount. */
    public BigDecimal interest(Arrangement arr, ConditionSet conds, LocalDate to) {
        Conditions c = conds.first(PropertyClass.INTEREST);
        if (c == null) return BigDecimal.ZERO;
        long days = Math.max(0, to.toEpochDay() - arr.getStartDate().toEpochDay());
        int basis = "ACT360".equals(c.text("dayBasis")) ? 360 : 365;
        return arr.getAmount().multiply(c.decimalOrZero("rate")).multiply(BigDecimal.valueOf(days))
                .divide(BigDecimal.valueOf(100L * basis), 2, RoundingMode.HALF_UP);
    }

    /**
     * Daily accrual for close of business: interest from the start date to the end of this day (capped at maturity),
     * less what is already accrued, goes to interest payable.
     */
    public BigDecimal accrue(Arrangement arr, ConditionSet conds, LocalDate date) {
        LocalDate to = date.plusDays(1).isAfter(arr.getMaturityDate()) ? arr.getMaturityDate() : date.plusDays(1);
        BigDecimal delta = interest(arr, conds, to).subtract(arr.getInterestAccrued());
        if (delta.signum() == 0) return delta;
        bookAccrual(arr, delta.max(BigDecimal.ZERO), delta.min(BigDecimal.ZERO).negate(), "accrual " + date);
        arr.setInterestAccrued(arr.getInterestAccrued().add(delta));
        return delta;
    }

    private void bookAccrual(Arrangement arr, BigDecimal accrual, BigDecimal release, String what) {
        accounting.raise(EventRequest.of(Events.DEPOSIT_INTEREST_ACCRUAL, arr.getCurrency()).source(arr.getArrangementId())
                .narrative("Deposit interest " + what + " " + arr.getArrangementId())
                .amount("ACCRUAL", accrual).amount("RELEASE", release).build());
    }

    /** Pays interest to date, takes charges for the event, then pays the whole balance to the settlement account. */
    public String payout(Arrangement arr, ConditionSet conds, String event, ArrangementState endState) {
        LocalDate today = dates.today();
        String ref = arr.getArrangementId() + "-" + event;
        BigDecimal interest = interest(arr, conds, today.isAfter(arr.getMaturityDate()) ? arr.getMaturityDate() : today);
        BigDecimal accrued = arr.getInterestAccrued();
        BigDecimal fromAccrual = interest.min(accrued);
        // Anything accrued beyond what is paid (e.g. a rate cut) is taken back first
        bookAccrual(arr, BigDecimal.ZERO, accrued.subtract(fromAccrual), "release " + event);
        arr.setInterestAccrued(BigDecimal.ZERO);
        if (interest.signum() > 0) {
            accounting.raise(EventRequest.of(Events.DEPOSIT_INTEREST, arr.getCurrency()).source(arr.getArrangementId())
                    .narrative("Deposit interest " + arr.getArrangementId()).role("DEPOSIT", arr.getAccountNumber())
                    .amount("ACCRUED_INTEREST", fromAccrual).amount("INTEREST", interest.subtract(fromAccrual)).build());
        }
        BigDecimal fees = charges.post(arr, conds, event, arr.getAmount(), arr.getAccountNumber(), arr.getArrangementId(), false);
        BigDecimal balance = accounts.get(arr.getAccountNumber()).getBalance();
        if (balance.signum() > 0) {
            accounting.raise(EventRequest.of(Events.DEPOSIT_REPAYMENT, arr.getCurrency()).source(arr.getArrangementId())
                    .narrative("Deposit repayment " + arr.getArrangementId() + " " + event)
                    .role("DEPOSIT", arr.getAccountNumber()).role("SETTLEMENT", arr.getSettlementAccount())
                    .amount("PRINCIPAL", balance).build());
        }
        accounts.close(arr.getAccountNumber());
        arr.setOutstandingPrincipal(BigDecimal.ZERO);
        arr.setState(endState);
        arr.setRecordStatus(RecordStatus.CLOSED);
        return "Interest " + interest + ", charges " + fees + ", paid " + balance + " to " + arr.getSettlementAccount();
    }
}
