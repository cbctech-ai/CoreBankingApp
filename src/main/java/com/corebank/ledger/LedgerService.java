package com.corebank.ledger;

import com.corebank.account.Account;
import com.corebank.account.AccountService;
import com.corebank.common.BankDateService;
import com.corebank.common.BusinessException;
import com.corebank.common.RecordStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * The only place where account balances change. Enforces double entry:
 * all legs share one currency and total debits equal total credits.
 */
@Service
@Transactional
public class LedgerService {

    private final LedgerEntryRepository repo;
    private final AccountService accounts;
    private final BankDateService dates;

    public LedgerService(LedgerEntryRepository repo, AccountService accounts, BankDateService dates) {
        this.repo = repo;
        this.accounts = accounts;
        this.dates = dates;
    }

    /**
     * @param checkFunds when true, customer accounts may not go below their available balance
     */
    public List<LedgerEntry> post(String ref, String narrative, List<Leg> legs, boolean checkFunds) {
        if (legs.size() < 2) throw BusinessException.badRequest("A posting needs at least two legs");
        BigDecimal dr = BigDecimal.ZERO, cr = BigDecimal.ZERO;
        String currency = null;
        List<Account> resolved = new ArrayList<>();
        for (Leg leg : legs) {
            if (leg.amount() == null || leg.amount().signum() <= 0) {
                throw BusinessException.badRequest("Posting amounts must be positive");
            }
            Account a = accounts.get(leg.accountNumber());
            if (a.getRecordStatus() != RecordStatus.LIVE) {
                throw BusinessException.badRequest("Account " + a.getAccountNumber() + " is not live (" + a.getRecordStatus() + ")");
            }
            if (a.isPostingRestricted()) {
                throw BusinessException.badRequest("Account " + a.getAccountNumber() + " has a posting restriction");
            }
            if (currency == null) currency = a.getCurrency();
            if (!currency.equals(a.getCurrency())) {
                throw BusinessException.badRequest("All legs must be in one currency (" + currency + " vs " + a.getCurrency() + ")");
            }
            if (leg.side() == LedgerEntry.Side.DEBIT) dr = dr.add(leg.amount()); else cr = cr.add(leg.amount());
            resolved.add(a);
        }
        if (dr.compareTo(cr) != 0) {
            throw BusinessException.badRequest("Posting is not balanced: debits " + dr + " credits " + cr);
        }

        LocalDate bookingDate = dates.today();
        List<LedgerEntry> out = new ArrayList<>();
        for (int i = 0; i < legs.size(); i++) {
            Leg leg = legs.get(i);
            Account a = resolved.get(i);
            BigDecimal amount = leg.amount().setScale(2, RoundingMode.HALF_EVEN);
            BigDecimal newBal = leg.side() == LedgerEntry.Side.DEBIT ? a.getBalance().subtract(amount) : a.getBalance().add(amount);
            if (checkFunds && leg.side() == LedgerEntry.Side.DEBIT
                    && (a.getCategory() == com.corebank.account.AccountCategory.CURRENT
                        || a.getCategory() == com.corebank.account.AccountCategory.SAVINGS)
                    && newBal.compareTo(a.getOverdraftLimit().negate()) < 0) {
                throw BusinessException.badRequest("Insufficient funds in account " + a.getAccountNumber()
                        + " (available " + a.available() + ", requested " + amount + ")");
            }
            a.setBalance(newBal);
            out.add(repo.save(new LedgerEntry(ref, a.getAccountNumber(), leg.side(), amount, a.getCurrency(), bookingDate, narrative, newBal)));
        }
        return out;
    }

    /** Posts the exact opposite of an earlier transaction. */
    public List<LedgerEntry> reverse(String originalRef, String reversalRef) {
        List<LedgerEntry> original = repo.findByTransactionRefOrderByIdAsc(originalRef);
        if (original.isEmpty()) throw BusinessException.notFound("Posting", originalRef);
        List<Leg> legs = original.stream().map(e -> new Leg(e.getAccountNumber(),
                e.getSide() == LedgerEntry.Side.DEBIT ? LedgerEntry.Side.CREDIT : LedgerEntry.Side.DEBIT,
                e.getAmount())).toList();
        return post(reversalRef, "Reversal of " + originalRef, legs, false);
    }

    @Transactional(readOnly = true)
    public List<LedgerEntry> statement(String accountNumber, LocalDate from, LocalDate to) {
        if (from == null && to == null) return repo.findByAccountNumberOrderByIdAsc(accountNumber);
        return repo.findByAccountNumberAndBookingDateBetweenOrderByIdAsc(accountNumber,
                from == null ? LocalDate.of(1900, 1, 1) : from, to == null ? LocalDate.of(9999, 12, 31) : to);
    }

    @Transactional(readOnly = true)
    public List<LedgerEntry> byRef(String ref) {
        return repo.findByTransactionRefOrderByIdAsc(ref);
    }
}
