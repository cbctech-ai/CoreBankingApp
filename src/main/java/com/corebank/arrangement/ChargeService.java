package com.corebank.arrangement;

import com.corebank.account.AccountService;
import com.corebank.account.InternalAccounts;
import com.corebank.ledger.Leg;
import com.corebank.ledger.LedgerService;
import com.corebank.product.Conditions;
import com.corebank.product.PropertyClass;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Calculates and posts CHARGE properties for an arrangement event (NEW, PAYOFF, MATURITY). */
@Service
@Transactional
public class ChargeService {

    private final AccountService accounts;
    private final LedgerService ledger;

    public ChargeService(AccountService accounts, LedgerService ledger) {
        this.accounts = accounts;
        this.ledger = ledger;
    }

    public static BigDecimal amount(Conditions c, BigDecimal base) {
        BigDecimal amt;
        if (c.decimal("amount") != null) {
            amt = c.decimal("amount");
        } else {
            amt = base.multiply(c.decimalOrZero("percentage")).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        }
        BigDecimal min = c.decimal("minimum");
        if (min != null && amt.compareTo(min) < 0) amt = min;
        return amt.setScale(2, RoundingMode.HALF_UP);
    }

    /** Total of the charges for an event, without posting. */
    public BigDecimal total(ConditionSet conds, String event, BigDecimal base) {
        return conds.all(PropertyClass.CHARGE).stream()
                .filter(c -> event.equals(c.text("event")))
                .map(c -> amount(c, base)).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Posts each charge for the event: DR payer account, CR fee income.
     * @return total charged
     */
    public BigDecimal post(Arrangement arr, ConditionSet conds, String event, BigDecimal base, String payerAccount,
                           String refPrefix, boolean checkFunds) {
        BigDecimal total = BigDecimal.ZERO;
        String income = accounts.internal(InternalAccounts.FEE_INCOME, arr.getCurrency()).getAccountNumber();
        for (Conditions c : conds.all(PropertyClass.CHARGE)) {
            if (!event.equals(c.text("event"))) continue;
            BigDecimal amt = amount(c, base);
            if (amt.signum() <= 0) continue;
            ledger.post(refPrefix + "-" + c.propertyId(), c.propertyId() + " " + arr.getArrangementId(),
                    List.of(Leg.debit(payerAccount, amt), Leg.credit(income, amt)), checkFunds);
            total = total.add(amt);
        }
        return total;
    }
}
