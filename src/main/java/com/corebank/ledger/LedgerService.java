package com.corebank.ledger;

import com.corebank.account.Account;
import com.corebank.account.AccountService;
import com.corebank.accounting.FxService;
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
import java.util.Map;
import java.util.TreeMap;

/**
 * Low-level posting engine and the only place where balances change. Modules do not call it directly:
 * they raise accounting events (see AccountingService), which turns them into legs through rules.
 * Enforces: positive amounts, live and unrestricted accounts, each leg in its account's currency,
 * total debits = total credits in every currency, and funds checks on customer accounts.
 * A posting may span currencies (each balanced on its own, through position accounts).
 * Every entry carries its local-currency equivalent at the booking date's mid rate.
 */
@Service
@Transactional
public class LedgerService {

    private final LedgerEntryRepository repo;
    private final PlBalanceRepository plBalances;
    private final AccountService accounts;
    private final BankDateService dates;
    private final FxService fx;

    public LedgerService(LedgerEntryRepository repo, PlBalanceRepository plBalances, AccountService accounts, BankDateService dates,
                         FxService fx) {
        this.repo = repo;
        this.plBalances = plBalances;
        this.accounts = accounts;
        this.dates = dates;
        this.fx = fx;
    }

    public record Posting(String ref, String eventRef, String currency, String narrative, List<Leg> legs,
                          boolean defaultCheckFunds, LocalDate valueDate, boolean reversal) {}

    public List<LedgerEntry> post(Posting p) {
        if (p.legs().size() < 2) throw BusinessException.badRequest("A posting needs at least two legs");
        Map<String, BigDecimal> net = new TreeMap<>();
        List<Account> resolved = new ArrayList<>();
        for (Leg leg : p.legs()) {
            if (leg.amount() == null || leg.amount().signum() <= 0) {
                throw BusinessException.badRequest("Posting amounts must be positive");
            }
            String ccy = leg.currencyOr(p.currency());
            Account a = null;
            if (!leg.isPl()) {
                a = accounts.get(leg.accountNumber());
                if (a.getRecordStatus() != RecordStatus.LIVE) {
                    throw BusinessException.badRequest("Account " + a.getAccountNumber() + " is not live (" + a.getRecordStatus() + ")");
                }
                if (a.isPostingRestricted() && !p.reversal()) {
                    throw BusinessException.badRequest("Account " + a.getAccountNumber() + " has a posting restriction");
                }
                if (!ccy.equals(a.getCurrency())) {
                    throw BusinessException.badRequest("Leg in " + ccy + " cannot post to account " + a.getAccountNumber()
                            + " which is in " + a.getCurrency());
                }
            }
            BigDecimal amt = leg.amount().setScale(2, RoundingMode.HALF_EVEN);
            net.merge(ccy, leg.side() == LedgerEntry.Side.DEBIT ? amt.negate() : amt, BigDecimal::add);
            resolved.add(a);
        }
        net.forEach((ccy, diff) -> {
            if (diff.signum() != 0) {
                throw BusinessException.badRequest("Posting is not balanced in " + ccy + ": credits minus debits = " + diff);
            }
        });

        LocalDate bookingDate = dates.today();
        LocalDate valueDate = p.valueDate() != null ? p.valueDate() : bookingDate;
        List<LedgerEntry> out = new ArrayList<>();
        for (int i = 0; i < p.legs().size(); i++) {
            Leg leg = p.legs().get(i);
            Account a = resolved.get(i);
            String ccy = leg.currencyOr(p.currency());
            BigDecimal amount = leg.amount().setScale(2, RoundingMode.HALF_EVEN);
            BigDecimal rate = fx.mid(ccy, bookingDate);
            BigDecimal amountLcy = fx.toLcy(amount, ccy, bookingDate);
            BigDecimal signed = leg.side() == LedgerEntry.Side.DEBIT ? amount.negate() : amount;
            BigDecimal signedLcy = leg.side() == LedgerEntry.Side.DEBIT ? amountLcy.negate() : amountLcy;
            if (a == null) {
                PlBalance b = plBalances.findById(PlBalance.key(leg.plCategory(), ccy))
                        .orElseGet(() -> plBalances.save(new PlBalance(leg.plCategory(), ccy)));
                b.add(signed, signedLcy);
                out.add(repo.save(new LedgerEntry(p.ref(), p.eventRef(), LedgerEntry.EntryType.PL, null, leg.plCategory(),
                        leg.side(), amount, ccy, amountLcy, rate, leg.transactionCode(), bookingDate, valueDate,
                        p.narrative(), p.reversal(), null)));
                continue;
            }
            BigDecimal newBal = a.getBalance().add(signed);
            boolean check = leg.checkFunds() != null ? leg.checkFunds() : p.defaultCheckFunds();
            if (check && leg.side() == LedgerEntry.Side.DEBIT && a.isFundsChecked()
                    && newBal.compareTo(a.getOverdraftLimit().negate()) < 0) {
                throw BusinessException.badRequest("Insufficient funds in account " + a.getAccountNumber()
                        + " (available " + a.available() + ", requested " + amount + ")");
            }
            a.setBalance(newBal);
            out.add(repo.save(new LedgerEntry(p.ref(), p.eventRef(), LedgerEntry.EntryType.ACCOUNT, a.getAccountNumber(), null,
                    leg.side(), amount, ccy, amountLcy, rate, leg.transactionCode(), bookingDate, valueDate,
                    p.narrative(), p.reversal(), newBal)));
        }
        return out;
    }

    /** Balance of an account counting only entries whose value date is on or before the given date. */
    @Transactional(readOnly = true)
    public BigDecimal valueDatedBalance(String accountNumber, LocalDate date) {
        return repo.findByAccountNumberOrderByIdAsc(accountNumber).stream()
                .filter(e -> !e.getValueDate().isAfter(date))
                .map(LedgerEntry::signed).reduce(BigDecimal.ZERO, BigDecimal::add);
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
