package com.corebank.arrangement;

import com.corebank.account.Account;
import com.corebank.account.AccountCategory;
import com.corebank.account.AccountService;
import com.corebank.account.InternalAccounts;
import com.corebank.common.BankDateService;
import com.corebank.common.RecordStatus;
import com.corebank.ledger.Leg;
import com.corebank.ledger.LedgerService;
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
    private final LedgerService ledger;
    private final ChargeService charges;
    private final BankDateService dates;

    public DepositsEngine(AccountService accounts, LedgerService ledger, ChargeService charges, BankDateService dates) {
        this.accounts = accounts;
        this.ledger = ledger;
        this.charges = charges;
        this.dates = dates;
    }

    public String onNew(Arrangement arr, ConditionSet conds, String authoriser) {
        LocalDate today = dates.today();
        Account dep = accounts.openForArrangement(arr.getCustomerId(), AccountCategory.DEPOSIT, arr.getCurrency(),
                arr.getProductId() + " " + arr.getArrangementId(), authoriser);
        arr.setAccountNumber(dep.getAccountNumber());
        arr.setStartDate(today);
        arr.setMaturityDate(today.plusMonths(arr.getTermMonths()));
        arr.setOutstandingPrincipal(arr.getAmount());
        arr.setState(ArrangementState.ACTIVE);
        ledger.post(arr.getArrangementId() + "-FUND", "Deposit funding " + arr.getArrangementId(), List.of(
                Leg.debit(arr.getSettlementAccount(), arr.getAmount()),
                Leg.credit(dep.getAccountNumber(), arr.getAmount())), true);
        BigDecimal fees = charges.post(arr, conds, "NEW", arr.getAmount(), arr.getSettlementAccount(), arr.getArrangementId() + "-NEW", true);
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

    /** Pays interest to date, takes charges for the event, then pays the whole balance to the settlement account. */
    public String payout(Arrangement arr, ConditionSet conds, String event, ArrangementState endState) {
        LocalDate today = dates.today();
        String ref = arr.getArrangementId() + "-" + event;
        BigDecimal interest = interest(arr, conds, today.isAfter(arr.getMaturityDate()) ? arr.getMaturityDate() : today);
        if (interest.signum() > 0) {
            String expense = accounts.internal(InternalAccounts.INTEREST_EXPENSE, arr.getCurrency()).getAccountNumber();
            ledger.post(ref + "-INT", "Deposit interest " + arr.getArrangementId(), List.of(
                    Leg.debit(expense, interest), Leg.credit(arr.getAccountNumber(), interest)), false);
        }
        BigDecimal fees = charges.post(arr, conds, event, arr.getAmount(), arr.getAccountNumber(), ref, false);
        BigDecimal balance = accounts.get(arr.getAccountNumber()).getBalance();
        if (balance.signum() > 0) {
            ledger.post(ref + "-PAY", "Deposit payout " + arr.getArrangementId(), List.of(
                    Leg.debit(arr.getAccountNumber(), balance), Leg.credit(arr.getSettlementAccount(), balance)), false);
        }
        accounts.close(arr.getAccountNumber());
        arr.setOutstandingPrincipal(BigDecimal.ZERO);
        arr.setState(endState);
        arr.setRecordStatus(RecordStatus.CLOSED);
        return "Interest " + interest + ", charges " + fees + ", paid " + balance + " to " + arr.getSettlementAccount();
    }
}
