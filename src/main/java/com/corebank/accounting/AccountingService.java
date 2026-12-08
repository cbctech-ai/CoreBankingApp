package com.corebank.accounting;

import com.corebank.account.AccountService;
import com.corebank.common.BankDateService;
import com.corebank.common.BusinessException;
import com.corebank.common.IdGenerator;
import com.corebank.ledger.Leg;
import com.corebank.ledger.LedgerEntry;
import com.corebank.ledger.LedgerService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/**
 * The accounting engine. Every module raises events here; rules turn each event into balanced
 * account and P&L entries, with transaction codes. Events can be reversed as a whole.
 */
@Service
@Transactional
public class AccountingService {

    private final AccountingRuleRepository rules;
    private final AccountingEventRepository events;
    private final TransactionCodeRepository codes;
    private final PlCategoryRepository plCategories;
    private final LedgerService ledger;
    private final AccountService accounts;
    private final IdGenerator ids;
    private final BankDateService dates;
    private final FxService fx;

    public AccountingService(AccountingRuleRepository rules, AccountingEventRepository events, TransactionCodeRepository codes,
                             PlCategoryRepository plCategories, LedgerService ledger, AccountService accounts,
                             IdGenerator ids, BankDateService dates, FxService fx) {
        this.fx = fx;
        this.rules = rules;
        this.events = events;
        this.codes = codes;
        this.plCategories = plCategories;
        this.ledger = ledger;
        this.accounts = accounts;
        this.ids = ids;
        this.dates = dates;
    }

    /**
     * Posts an event. Returns null when every amount is zero (nothing to book).
     * A value date after today stores the event as PENDING_VALUE_DATE (checked now, booked by close of business
     * when the date arrives); a past value date books today with that value date (back-valued).
     */
    public AccountingEvent raise(EventRequest r) {
        if (r.amounts().isEmpty()) return null;
        LocalDate today = dates.today();
        LocalDate valueDate = r.valueDate() != null ? r.valueDate() : today;
        List<Leg> legs = buildLegs(r);
        String ref = ids.reference("EV");
        String narrative = r.narrative() != null ? r.narrative() : r.eventType();
        Map<String, String> amts = new LinkedHashMap<>();
        r.amounts().forEach((k, v) -> amts.put(k, v.toPlainString()));
        AccountingEvent ev = new AccountingEvent(ref, r.eventType(), r.sourceRef(), r.currency(), today, valueDate,
                narrative, r.roles(), amts);
        ev.setAmountCurrencies(r.amountCurrencies());
        ev.setCheckFunds(r.checkFunds());
        if (valueDate.isAfter(today)) {
            ev.setStatus(AccountingEvent.Status.PENDING_VALUE_DATE);
            return events.save(ev);
        }
        ledger.post(new LedgerService.Posting(ref, ref, r.currency(), narrative, legs, false, valueDate, false));
        return events.save(ev);
    }

    /** Turns an event into legs through its rules; checks roles, currencies and that every amount is booked. */
    private List<Leg> buildLegs(EventRequest r) {
        List<AccountingRule> legsDef = rules.findByEventTypeOrderByLegNoAsc(r.eventType());
        if (legsDef.isEmpty()) throw BusinessException.badRequest("No accounting rules are defined for event " + r.eventType());
        for (String ccy : new HashSet<>(r.amountCurrencies().values())) {
            if (!fx.hasRate(ccy, dates.today())) throw BusinessException.badRequest("No exchange rate for " + ccy);
        }
        if (!fx.hasRate(r.currency(), dates.today())) throw BusinessException.badRequest("No exchange rate for " + r.currency());
        Set<String> used = new HashSet<>();
        List<Leg> legs = new ArrayList<>();
        for (AccountingRule rule : legsDef) {
            BigDecimal amt = r.amounts().get(rule.getAmountType());
            if (amt == null || amt.signum() == 0) continue;
            if (amt.signum() < 0) throw BusinessException.badRequest("Amount " + rule.getAmountType() + " cannot be negative");
            used.add(rule.getAmountType());
            String ccy = r.currencyOf(rule.getAmountType());
            boolean check = r.checkFunds() != null ? r.checkFunds() : rule.isCheckFunds();
            String target = rule.getTarget();
            if (target.startsWith("PL:")) {
                legs.add(new Leg(null, target.substring(3), rule.getSide(), amt, rule.getTransactionCode(), false, ccy));
            } else {
                legs.add(new Leg(resolveAccount(target, r, ccy), null, rule.getSide(), amt, rule.getTransactionCode(), check, ccy));
            }
        }
        for (String type : r.amounts().keySet()) {
            if (!used.contains(type)) {
                throw BusinessException.badRequest("Accounting rules for " + r.eventType() + " do not book amount type " + type);
            }
        }
        return legs;
    }

    private String resolveAccount(String target, EventRequest r, String currency) {
        if (target.startsWith("ROLE:")) {
            String role = target.substring(5);
            String acc = r.roles().get(role);
            if (acc == null) throw BusinessException.badRequest("Event " + r.eventType() + " needs an account for role " + role);
            return acc;
        }
        if (target.startsWith("INTERNAL:")) {
            return accounts.internal(target.substring(9), currency).getAccountNumber();
        }
        throw BusinessException.badRequest("Unknown rule target " + target);
    }

    private static EventRequest toRequest(AccountingEvent e) {
        Map<String, BigDecimal> amts = new LinkedHashMap<>();
        e.getAmounts().forEach((k, v) -> amts.put(k, new BigDecimal(v)));
        return new EventRequest(e.getEventType(), e.getSourceRef(), e.getCurrency(), e.getNarrative(), e.getRoles(), amts,
                e.getCheckFunds(), new LinkedHashMap<>(e.getAmountCurrencies()), e.getValueDate());
    }

    /**
     * Books forward-valued events whose value date has arrived. An event that would overdraw an account stays pending,
     * with the reason in lastError, and is tried again at the next close of business.
     */
    public List<AccountingEvent> releaseDue(LocalDate date) {
        List<AccountingEvent> out = new ArrayList<>();
        for (AccountingEvent e : events.findByStatusAndValueDateLessThanEqualOrderByReferenceAsc(AccountingEvent.Status.PENDING_VALUE_DATE, date)) {
            List<Leg> legs = buildLegs(toRequest(e));
            String shortfall = fundsShortfall(legs);
            if (shortfall != null) {
                e.setLastError(shortfall);
                continue;
            }
            ledger.post(new LedgerService.Posting(e.getReference(), e.getReference(), e.getCurrency(), e.getNarrative(), legs,
                    false, e.getValueDate(), false));
            e.setStatus(AccountingEvent.Status.POSTED);
            e.setBookingDate(dates.today());
            e.setLastError(null);
            out.add(e);
        }
        return out;
    }

    /** Checked here, before posting, so that a failed forward event does not roll back the whole close of business. */
    private String fundsShortfall(List<Leg> legs) {
        Map<String, BigDecimal> debits = new LinkedHashMap<>();
        for (Leg l : legs) {
            if (l.isPl() || l.side() != LedgerEntry.Side.DEBIT || !Boolean.TRUE.equals(l.checkFunds())) continue;
            debits.merge(l.accountNumber(), l.amount(), BigDecimal::add);
        }
        for (Map.Entry<String, BigDecimal> d : debits.entrySet()) {
            var a = accounts.get(d.getKey());
            if (a.isFundsChecked() && a.available().compareTo(d.getValue()) < 0) {
                return "Insufficient funds in account " + a.getAccountNumber() + " (available " + a.available()
                        + ", needed " + d.getValue() + ")";
            }
        }
        return null;
    }

    /** Reverses every entry of an event (no funds check) and links the two events. A pending event is cancelled instead. */
    public AccountingEvent reverse(String eventRef, String reason) {
        AccountingEvent original = get(eventRef);
        if (original.getStatus() == AccountingEvent.Status.PENDING_VALUE_DATE) {
            original.setStatus(AccountingEvent.Status.CANCELLED);
            original.setLastError(reason != null ? "Cancelled: " + reason : "Cancelled");
            return original;
        }
        if (original.getStatus() != AccountingEvent.Status.POSTED) {
            throw BusinessException.badRequest("Event " + eventRef + " is " + original.getStatus());
        }
        if (original.getReversalOf() != null) throw BusinessException.badRequest("Event " + eventRef + " is itself a reversal");
        List<LedgerEntry> entries = ledger.byEvent(eventRef);
        List<Leg> legs = entries.stream().map(e -> new Leg(e.getAccountNumber(), e.getPlCategory(),
                e.getSide() == LedgerEntry.Side.DEBIT ? LedgerEntry.Side.CREDIT : LedgerEntry.Side.DEBIT,
                e.getAmount(), e.getTransactionCode(), false, e.getCurrency())).toList();
        String ref = ids.reference("EV");
        String narrative = "Reversal of " + eventRef + (reason != null ? " (" + reason + ")" : "");
        ledger.post(new LedgerService.Posting(ref, ref, original.getCurrency(), narrative, legs, false, original.getValueDate(), true));
        AccountingEvent rev = new AccountingEvent(ref, original.getEventType(), original.getSourceRef(), original.getCurrency(),
                dates.today(), original.getValueDate(), narrative, original.getRoles(), original.getAmounts());
        rev.setAmountCurrencies(original.getAmountCurrencies());
        rev.setReversalOf(eventRef);
        original.setStatus(AccountingEvent.Status.REVERSED);
        original.setReversedBy(ref);
        return events.save(rev);
    }

    /** Reverses (or cancels, if still pending) every event raised by a module record, e.g. one teller transaction. */
    public List<AccountingEvent> reverseSource(String sourceRef, String reason) {
        List<AccountingEvent> out = new ArrayList<>();
        for (AccountingEvent e : events.findBySourceRefOrderByReferenceAsc(sourceRef)) {
            boolean live = (e.getStatus() == AccountingEvent.Status.POSTED && e.getReversalOf() == null)
                    || e.getStatus() == AccountingEvent.Status.PENDING_VALUE_DATE;
            if (live) out.add(reverse(e.getReference(), reason));
        }
        if (out.isEmpty()) throw BusinessException.badRequest("Nothing to reverse for " + sourceRef);
        return out;
    }

    @Transactional(readOnly = true)
    public List<AccountingEvent> pending() { return events.findByStatusOrderByValueDateAscReferenceAsc(AccountingEvent.Status.PENDING_VALUE_DATE); }

    // ---------------------------------------------------------------- rule configuration

    public record RuleLeg(LedgerEntry.Side side, String target, String amountType, String transactionCode, boolean checkFunds) {}

    /** Replaces all legs of an event type. Each amount type must have as many debit as credit legs. */
    public List<AccountingRule> defineRules(String eventType, List<RuleLeg> legs) {
        String type = eventType.toUpperCase();
        if (legs == null || legs.size() < 2) throw BusinessException.badRequest("An event needs at least two legs");
        Map<String, Integer> balance = new HashMap<>();
        for (RuleLeg l : legs) {
            if (l.side() == null || l.target() == null || l.amountType() == null) {
                throw BusinessException.badRequest("Each leg needs side, target and amountType");
            }
            String t = l.target().toUpperCase();
            if (t.startsWith("PL:")) {
                if (!plCategories.existsById(t.substring(3))) throw BusinessException.badRequest("Unknown P&L category " + t.substring(3));
            } else if (!t.startsWith("ROLE:") && !t.startsWith("INTERNAL:")) {
                throw BusinessException.badRequest("Target must start with ROLE:, INTERNAL: or PL: (" + l.target() + ")");
            }
            if (l.transactionCode() != null && !codes.existsById(l.transactionCode())) {
                throw BusinessException.badRequest("Unknown transaction code " + l.transactionCode());
            }
            balance.merge(l.amountType().toUpperCase(), l.side() == LedgerEntry.Side.DEBIT ? 1 : -1, Integer::sum);
        }
        balance.forEach((amt, n) -> {
            if (n != 0) throw BusinessException.badRequest("Amount type " + amt + " needs the same number of debit and credit legs");
        });
        rules.deleteByEventType(type);
        rules.flush();
        List<AccountingRule> out = new ArrayList<>();
        int no = 1;
        for (RuleLeg l : legs) {
            out.add(rules.save(new AccountingRule(type, no++, l.side(), l.target().toUpperCase(), l.amountType().toUpperCase(),
                    l.transactionCode(), l.checkFunds())));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public List<AccountingRule> listRules() { return rules.findAllByOrderByEventTypeAscLegNoAsc(); }

    @Transactional(readOnly = true)
    public AccountingEvent get(String ref) {
        return events.findById(ref).orElseThrow(() -> BusinessException.notFound("Accounting event", ref));
    }

    @Transactional(readOnly = true)
    public List<AccountingEvent> bySource(String sourceRef) { return events.findBySourceRefOrderByReferenceAsc(sourceRef); }

    @Transactional(readOnly = true)
    public List<AccountingEvent> onDate(java.time.LocalDate date) { return events.findByBookingDateOrderByReferenceAsc(date); }
}
