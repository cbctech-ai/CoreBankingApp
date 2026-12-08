package com.corebank.ledger;

import com.corebank.account.Account;
import com.corebank.account.AccountCategory;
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
 * Low-level posting engine and the only place where balances change. Modules do not call it directly:
 * they raise accounting events (see AccountingService), which turns them into legs through rules.
 * Enforces: one currency per posting, positive amounts, live and unrestricted accounts,
 * total debits = total credits, and funds checks on customer accounts.
 */
@Service
@Transactional
public class LedgerService {

    private final LedgerEntryRepository repo;
    private final PlBalanceRepository plBalances;
    private final AccountService accounts;
    private final BankDateService dates;

    public LedgerService(LedgerEntryRepository repo, PlBalanceRepository plBalances, AccountService accounts, BankDateService dates) {
        this.repo = repo;
        this.plBalances = plBalances;
        this.accounts = accounts;
        this.dates = dates;
    }

    public record Posting(String ref, String eventRef, String currency, String narrative, List<Leg> legs,
                          boolean defaultCheckFunds, LocalDate valueDate, boolean reversal) {}

    public List<LedgerEntry> post(Posting p) {
        if (p.legs().size() < 2) throw BusinessException.badRequest("A posting needs at least two legs");
        BigDecimal dr = BigDecimal.ZERO, cr = BigDecimal.ZERO;
        List<Account> resolved = new ArrayList<>();
        for (Leg leg : p.legs()) {
            if (leg.amount() == null || leg.amount().signum() <= 0) {
                throw BusinessException.badRequest("Posting amounts must be positive");
            }
            Account a = null;
            if (!leg.isPl()) {
                a = accounts.get(leg.accountNumber());
                if (a.getRecordStatus() != RecordStatus.LIVE) {
                    throw BusinessException.badRequest("Account " + a.getAccountNumber() + " is not live (" + a.getRecordStatus() + ")");
                }
                if (a.isPostingRestricted() && !p.reversal()) {
                    throw BusinessException.badRequest("Account " + a.getAccountNumber() + " has a posting restriction");
                }
                if (!p.currency().equals(a.getCurrency())) {
                    throw BusinessException.badRequest("All legs must be in " + p.currency() + " (account " + a.getAccountNumber() + " is " + a.getCurrency() + ")");
                }
            }
            BigDecimal amt = leg.amount().setScale(2, RoundingMode.HALF_EVEN);
            if (leg.side() == LedgerEntry.Side.DEBIT) dr = dr.add(amt); else cr = cr.add(amt);
            resolved.add(a);
        }
        if (dr.compareTo(cr) != 0) {
            throw BusinessException.badRequest("Posting is not balanced: debits " + dr + " credits " + cr);
        }

        LocalDate bookingDate = dates.today();
        LocalDate valueDate = p.valueDate() != null ? p.valueDate() : bookingDate;
        List<LedgerEntry> out = new ArrayList<>();
        for (int i = 0; i < p.legs().size(); i++) {
            Leg leg = p.legs().get(i);
            Account a = resolved.get(i);
            BigDecimal amount = leg.amount().setScale(2, RoundingMode.HALF_EVEN);
            BigDecimal signed = leg.side() == LedgerEntry.Side.DEBIT ? amount.negate() : amount;
            if (a == null) {
                PlBalance b = plBalances.findById(PlBalance.key(leg.plCategory(), p.currency()))
                        .orElseGet(() -> plBalances.save(new PlBalance(leg.plCategory(), p.currency())));
                b.add(signed, signed);
                out.add(repo.save(new LedgerEntry(p.ref(), p.eventRef(), LedgerEntry.EntryType.PL, null, leg.plCategory(),
                        leg.side(), amount, p.currency(), amount, BigDecimal.ONE, leg.transactionCode(), bookingDate, valueDate,
                        p.narrative(), p.reversal(), null)));
                continue;
            }
            BigDecimal newBal = a.getBalance().add(signed);
            boolean check = leg.checkFunds() != null ? leg.checkFunds() : p.defaultCheckFunds();
            if (check && leg.side() == LedgerEntry.Side.DEBIT
                    && (a.getCategory() == AccountCategory.CURRENT || a.getCategory() == AccountCategory.SAVINGS)
                    && newBal.compareTo(a.getOverdraftLimit().negate()) < 0) {
                throw BusinessException.badRequest("Insufficient funds in account " + a.getAccountNumber()
                        + " (available " + a.available() + ", requested " + amount + ")");
            }
            a.setBalance(newBal);
            out.add(repo.save(new LedgerEntry(p.ref(), p.eventRef(), LedgerEntry.EntryType.ACCOUNT, a.getAccountNumber(), null,
                    leg.side(), amount, a.getCurrency(), amount, BigDecimal.ONE, leg.transactionCode(), bookingDate, valueDate,
                    p.narrative(), p.reversal(), newBal)));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public List<LedgerEntry> statement(String accountNumber, LocalDate from, LocalDate to) {
        if (from == null && to == null) return repo.findByAccountNumberOrderByIdAsc(accountNumber);
        return repo.findByAccountNumberAndBookingDateBetweenOrderByIdAsc(accountNumber,
                from == null ? LocalDate.of(1900, 1, 1) : from, to == null ? LocalDate.of(9999, 12, 31) : to);
    }

    @Transactional(readOnly = true)
    public List<LedgerEntry> byRef(String ref) { return repo.findByTransactionRefOrderByIdAsc(ref); }

    @Transactional(readOnly = true)
    public List<LedgerEntry> byEvent(String eventRef) { return repo.findByEventRefOrderByIdAsc(eventRef); }

    @Transactional(readOnly = true)
    public List<LedgerEntry> journal(LocalDate date) { return repo.findByBookingDateOrderByIdAsc(date); }

    @Transactional(readOnly = true)
    public List<PlBalance> plBalances() { return plBalances.findAll(); }
}
