package com.corebank.account;

import com.corebank.common.BankDateService;
import com.corebank.common.BusinessException;
import com.corebank.common.IdGenerator;
import com.corebank.common.RecordStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional
public class AccountService {

    public static final String SYSTEM_USER = "SYSTEM";

    private final AccountRepository repo;
    private final IdGenerator ids;
    private final BankDateService dates;

    public AccountService(AccountRepository repo, IdGenerator ids, BankDateService dates) {
        this.repo = repo;
        this.ids = ids;
        this.dates = dates;
    }

    /** Opens a live ledger account for an authorised arrangement. */
    public Account openForArrangement(String customerId, AccountCategory category, String currency, String title,
                                      String productGroup, String authoriser) {
        Account a = new Account(ids.accountNumber(), category, currency);
        a.setProductGroup(productGroup);
        a.setCustomerId(customerId);
        a.setTitle(title);
        a.setOpeningDate(dates.today());
        a.markInput(SYSTEM_USER);
        a.markAuthorised(authoriser.equalsIgnoreCase(SYSTEM_USER) ? "SYSTEM_AUTH" : authoriser);
        return repo.save(a);
    }

    /** Closes an account; balance and accrued interest must be zero. */
    public Account close(String number) {
        Account a = get(number);
        if (a.getRecordStatus() != RecordStatus.LIVE) {
            throw BusinessException.badRequest("Only live accounts can be closed");
        }
        if (a.getBalance().signum() != 0 || a.getAccruedInterest().signum() != 0) {
            throw BusinessException.badRequest("Account balance and accrued interest must be zero before closure");
        }
        a.setRecordStatus(RecordStatus.CLOSED);
        a.setClosingDate(dates.today());
        return a;
    }

    public Account setPostingRestriction(String number, boolean restricted) {
        Account a = get(number);
        a.setPostingRestricted(restricted);
        return a;
    }

    @Transactional(readOnly = true)
    public Account get(String number) {
        return repo.findById(number).orElseThrow(() -> BusinessException.notFound("Account", number));
    }

    @Transactional(readOnly = true)
    public List<Account> list() { return repo.findAll(); }

    @Transactional(readOnly = true)
    public List<Account> byCustomer(String customerId) { return repo.findByCustomerId(customerId); }

    /** Returns the internal account for a code and currency, creating it if it doesn't exist yet. */
    public Account internal(String code, String currency) {
        return repo.findByInternalCodeAndCurrency(code, currency).orElseGet(() -> {
            Account a = new Account(InternalAccounts.number(code, currency), AccountCategory.INTERNAL, currency);
            a.setInternalCode(code);
            a.setTitle(code.replace('_', ' ') + " " + currency);
            a.setOpeningDate(dates.today());
            a.markInput(SYSTEM_USER);
            a.markAuthorised("SYSTEM_INIT");
            return repo.save(a);
        });
    }

    public void ensureInternalAccounts(String currency) {
        for (String code : InternalAccounts.ALL) internal(code, currency);
    }
}
