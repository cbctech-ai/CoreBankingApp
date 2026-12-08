package com.corebank.arrangement;

import com.corebank.account.Account;
import com.corebank.account.AccountService;
import com.corebank.common.BankDateService;
import com.corebank.product.Conditions;
import com.corebank.product.ProductGroup;
import com.corebank.product.PropertyClass;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/** ACCOUNTS line: current and savings accounts. */
@Service
@Transactional
public class AccountsEngine {

    private final AccountService accounts;
    private final ChargeService charges;
    private final BankDateService dates;

    public AccountsEngine(AccountService accounts, ChargeService charges, BankDateService dates) {
        this.accounts = accounts;
        this.charges = charges;
        this.dates = dates;
    }

    public String onNew(Arrangement arr, ProductGroup group, ConditionSet conds, String authoriser) {
        Account a = accounts.openForArrangement(arr.getCustomerId(), group.getAccountCategory(), arr.getCurrency(),
                arr.getProductId() + " " + arr.getArrangementId(), group.getId(), authoriser);
        arr.setAccountNumber(a.getAccountNumber());
        arr.setStartDate(dates.today());
        arr.setState(ArrangementState.ACTIVE);
        sync(arr, conds);
        String payer = arr.getSettlementAccount() != null ? arr.getSettlementAccount() : a.getAccountNumber();
        BigDecimal fee = charges.post(arr, conds, "NEW", BigDecimal.ZERO, payer, arr.getArrangementId(),
                arr.getSettlementAccount() != null);
        return "Account " + a.getAccountNumber() + " opened (" + group.getAccountCategory() + ")"
                + (fee.signum() > 0 ? ", charges " + fee : "");
    }

    /** Copies interest rate and overdraft limit from the conditions onto the ledger account. */
    public void sync(Arrangement arr, ConditionSet conds) {
        Account a = accounts.get(arr.getAccountNumber());
        Conditions interest = conds.first(PropertyClass.INTEREST);
        Conditions limit = conds.first(PropertyClass.LIMIT);
        a.setInterestRate(interest == null ? BigDecimal.ZERO : interest.decimalOrZero("rate"));
        a.setOverdraftLimit(limit == null ? BigDecimal.ZERO : limit.decimalOrZero("overdraftLimit"));
    }

    public String close(Arrangement arr) {
        accounts.close(arr.getAccountNumber());
        arr.setState(ArrangementState.CLOSED);
        return "Account " + arr.getAccountNumber() + " closed";
    }
}
