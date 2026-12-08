package com.corebank.cob;

import com.corebank.account.Account;
import com.corebank.account.AccountCategory;
import com.corebank.account.AccountRepository;
import com.corebank.account.AccountService;
import com.corebank.arrangement.ArrangementService;
import com.corebank.common.BankDate;
import com.corebank.common.BankDateService;
import com.corebank.common.RecordStatus;
import com.corebank.accounting.AccountingEvent;
import com.corebank.accounting.AccountingService;
import com.corebank.accounting.FxRevaluationService;
import com.corebank.accounting.EventRequest;
import com.corebank.accounting.Events;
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
 * 1. Accrue daily credit interest on current and savings accounts that have a rate, and book it to interest payable.
 * 2. On the last day of the month, capitalise accrued interest into the accounts.
 * 3. Arrangements: accrue loan and deposit interest, collect due instalments, flag overdue ones, mature deposits.
 * 4. Revalue currency positions at today's rates.
 * 5. Move the bank date to the next day.
 * 6. Book forward-valued events whose value date is the new business date.
 */
@Service
public class CloseOfBusinessService {

    private final AccountRepository accountRepo;
    private final AccountService accounts;
    private final AccountingService accounting;
    private final ArrangementService arrangements;
    private final BankDateService dates;
    private final FxRevaluationService revaluation;

    public CloseOfBusinessService(AccountRepository accountRepo, AccountService accounts, AccountingService accounting,
                                  ArrangementService arrangements, BankDateService dates, FxRevaluationService revaluation) {
        this.revaluation = revaluation;
        this.accountRepo = accountRepo;
        this.accounts = accounts;
        this.accounting = accounting;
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
            // Keep interest payable in line with the accrual, in whole cents
            BigDecimal target = a.getAccruedInterest().setScale(2, RoundingMode.DOWN);
            BigDecimal delta = target.subtract(a.getInterestAccrualBooked());
            if (delta.signum() != 0) {
                accounting.raise(EventRequest.of(Events.ACCOUNT_INTEREST_ACCRUAL, a.getCurrency()).source(a.getAccountNumber())
                        .narrative("Credit interest accrual " + today)
                        .amount("ACCRUAL", delta.max(BigDecimal.ZERO)).amount("RELEASE", delta.min(BigDecimal.ZERO).negate()).build());
                a.setInterestAccrualBooked(target);
            }
            if (monthEnd) {
                BigDecimal pay = target;
                if (pay.signum() > 0) {
                    BigDecimal fromAccrual = pay.min(a.getInterestAccrualBooked());
                    accounting.raise(EventRequest.of(Events.ACCOUNT_CREDIT_INTEREST, a.getCurrency()).source(a.getAccountNumber())
                            .narrative("Credit interest " + today.getMonth()).role("CUSTOMER", a.getAccountNumber())
                            .amount("ACCRUED_INTEREST", fromAccrual).amount("INTEREST", pay.subtract(fromAccrual)).build());
                    a.setAccruedInterest(a.getAccruedInterest().subtract(pay));
                    a.setInterestAccrualBooked(a.getInterestAccrualBooked().subtract(fromAccrual));
                    capitalised++;
                }
            }
        }

        Map<String, Object> aa = arrangements.closeOfBusiness(today);
        BigDecimal reval = revaluation.revalue(today);
        BankDate next = dates.advance();
        List<AccountingEvent> released = accounting.releaseDue(next.getToday());
        long stillPending = accounting.pending().stream().filter(e -> !e.getValueDate().isAfter(next.getToday())).count();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("businessDateClosed", today);
        out.put("newBusinessDate", next.getToday());
        out.put("accountsAccrued", accrued);
        out.put("interestCapitalised", capitalised);
        out.putAll(aa);
        out.put("fxRevaluation", reval);
        out.put("forwardEventsBooked", released.size());
        out.put("forwardEventsWaiting", stillPending);
        return out;
    }
}
