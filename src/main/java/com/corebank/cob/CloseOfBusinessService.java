package com.corebank.cob;

import com.corebank.account.Account;
import com.corebank.account.AccountCategory;
import com.corebank.account.AccountRepository;
import com.corebank.account.AccountService;
import com.corebank.account.InternalAccounts;
import com.corebank.arrangement.ArrangementService;
import com.corebank.common.BankDate;
import com.corebank.common.BankDateService;
import com.corebank.common.RecordStatus;
import com.corebank.ledger.Leg;
import com.corebank.ledger.LedgerService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * End-of-day batch, run once per business date:
 * 1. Accrue daily credit interest on current and savings accounts that have a rate.
 * 2. On the last day of the month, capitalise accrued interest into the accounts.
 * 3. Lending: collect due instalments and flag overdue ones.
 * 4. Deposits: pay out deposits that reach maturity.
 * 5. Move the bank date to the next day.
 */
@Service
public class CloseOfBusinessService {

    private final AccountRepository accountRepo;
    private final AccountService accounts;
    private final LedgerService ledger;
    private final ArrangementService arrangements;
    private final BankDateService dates;

    public CloseOfBusinessService(AccountRepository accountRepo, AccountService accounts, LedgerService ledger,
                                  ArrangementService arrangements, BankDateService dates) {
        this.accountRepo = accountRepo;
        this.accounts = accounts;
        this.ledger = ledger;
        this.arrangements = arrangements;
        this.dates = dates;
    }

    @Transactional
    public Map<String, Object> run() {
        LocalDate today = dates.today();
        boolean monthEnd = today.plusDays(1).getDayOfMonth() == 1;

        int accrued = 0, capitalised = 0;
        List<Account> interestBearing = new ArrayList<>(accountRepo.findByCategoryAndRecordStatus(AccountCategory.SAVINGS, RecordStatus.LIVE));
        interestBearing.addAll(accountRepo.findByCategoryAndRecordStatus(AccountCategory.CURRENT, RecordStatus.LIVE));
        for (Account a : interestBearing) {
            if (a.getInterestRate().signum() > 0 && a.getBalance().signum() > 0) {
                BigDecimal daily = a.getBalance().multiply(a.getInterestRate())
                        .divide(BigDecimal.valueOf(36500), MathContext.DECIMAL64)
                        .setScale(6, RoundingMode.HALF_UP);
                a.setAccruedInterest(a.getAccruedInterest().add(daily));
                accrued++;
            }
            if (monthEnd) {
                BigDecimal pay = a.getAccruedInterest().setScale(2, RoundingMode.DOWN);
                if (pay.signum() > 0) {
                    String expense = accounts.internal(InternalAccounts.INTEREST_EXPENSE, a.getCurrency()).getAccountNumber();
                    ledger.post("INT-" + a.getAccountNumber() + "-" + today, "Credit interest " + today.getMonth(),
                            List.of(Leg.debit(expense, pay), Leg.credit(a.getAccountNumber(), pay)), false);
                    a.setAccruedInterest(a.getAccruedInterest().subtract(pay));
                    capitalised++;
                }
            }
        }

        Map<String, Object> aa = arrangements.closeOfBusiness(today);
        BankDate next = dates.advance();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("businessDateClosed", today);
        out.put("newBusinessDate", next.getToday());
        out.put("accountsAccrued", accrued);
        out.put("interestCapitalised", capitalised);
        out.putAll(aa);
        return out;
    }
}
