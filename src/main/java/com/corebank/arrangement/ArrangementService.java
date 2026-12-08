package com.corebank.arrangement;

import com.corebank.account.Account;
import com.corebank.account.AccountCategory;
import com.corebank.account.AccountService;
import com.corebank.common.BankDateService;
import com.corebank.common.BusinessException;
import com.corebank.common.IdGenerator;
import com.corebank.common.RecordStatus;
import com.corebank.customer.CustomerService;
import com.corebank.product.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/** Creates arrangements from products and runs their activities through maker-checker. */
@Service
@Transactional
public class ArrangementService {

    private final ArrangementRepository arrangements;
    private final ArrangementActivityRepository activities;
    private final InstallmentRepository installments;
    private final ConditionService conditions;
    private final ProductCatalogService catalog;
    private final CustomerService customers;
    private final AccountService accounts;
    private final AccountsEngine accountsEngine;
    private final LendingEngine lending;
    private final DepositsEngine deposits;
    private final IdGenerator ids;
    private final BankDateService dates;

    public ArrangementService(ArrangementRepository arrangements, ArrangementActivityRepository activities,
                              InstallmentRepository installments, ConditionService conditions, ProductCatalogService catalog,
                              CustomerService customers, AccountService accounts, AccountsEngine accountsEngine,
                              LendingEngine lending, DepositsEngine deposits, IdGenerator ids, BankDateService dates) {
        this.arrangements = arrangements;
        this.activities = activities;
        this.installments = installments;
        this.conditions = conditions;
        this.catalog = catalog;
        this.customers = customers;
        this.accounts = accounts;
        this.accountsEngine = accountsEngine;
        this.lending = lending;
        this.deposits = deposits;
        this.ids = ids;
        this.dates = dates;
    }

    // ================================================================ NEW

    /** Input of a NEW arrangement: resolves and validates conditions, stores everything as UNAUTHORISED. */
    public ArrangementActivity create(ArrangementRequest r, String user) {
        LocalDate today = dates.today();
        customers.requireActive(r.customerId());
        Product product = catalog.product(r.productId());
        ProductGroup group = catalog.group(product.getGroupId());
        ProductVersion version = catalog.effective(product.getId(), today);
        ProductLine line = product.getLine();

        String currency = r.currency() == null || r.currency().isBlank() ? product.getCurrencies().get(0) : r.currency().toUpperCase();
        if (!product.getCurrencies().contains(currency)) {
            throw BusinessException.badRequest("Product " + product.getId() + " is not offered in " + currency + " " + product.getCurrencies());
        }
        String settlement = r.settlementAccount() == null || r.settlementAccount().isBlank() ? null : r.settlementAccount();
        if (settlement == null && line != ProductLine.ACCOUNTS) {
            throw BusinessException.badRequest("A settlement account is required for " + line);
        }
        if (settlement != null) checkSettlement(settlement, r.customerId(), currency);

        Map<String, Map<String, String>> negotiated = new HashMap<>();
        if (r.conditions() != null) r.conditions().forEach((k, v) -> negotiated.put(k.toUpperCase(), v));
        for (String prop : negotiated.keySet()) {
            if (version.condition(prop) == null) throw BusinessException.badRequest("Product has no property " + prop);
        }

        Map<String, Map<String, String>> resolved = new LinkedHashMap<>();
        for (ProductCondition pc : version.getConditions()) {
            Map<String, String> values = new LinkedHashMap<>(pc.getAttributes());
            Map<String, String> asked = new LinkedHashMap<>(negotiated.getOrDefault(pc.getPropertyId(), Map.of()));
            if (pc.getPropertyClass() == PropertyClass.TERM_AMOUNT) {
                if (r.amount() != null) asked.putIfAbsent("amount", r.amount().toPlainString());
                if (r.termMonths() != null) asked.putIfAbsent("termMonths", r.termMonths().toString());
            }
            applyNegotiation(pc, values, asked, true);
            resolved.put(pc.getPropertyId(), values);
        }

        BigDecimal amount = null;
        Integer term = null;
        if (line != ProductLine.ACCOUNTS) {
            ProductCondition ta = version.getConditions().stream()
                    .filter(c -> c.getPropertyClass() == PropertyClass.TERM_AMOUNT).findFirst()
                    .orElseThrow(() -> BusinessException.badRequest("Product has no TERM_AMOUNT property"));
            Conditions t = new Conditions(ta.getPropertyId(), PropertyClass.TERM_AMOUNT, resolved.get(ta.getPropertyId()));
            amount = t.decimal("amount");
            term = t.integer("termMonths");
            if (amount == null || amount.signum() <= 0) throw BusinessException.badRequest("Amount is required");
            if (term == null || term < 1) throw BusinessException.badRequest("Term in months is required");
            within("Amount", amount, t.decimal("minAmount"), t.decimal("maxAmount"));
            within("Term", BigDecimal.valueOf(term), dec(t.integer("minTermMonths")), dec(t.integer("maxTermMonths")));
        }
        if (line == ProductLine.LENDING) {
            ConditionSet trial = new ConditionSet();
            version.getConditions().forEach(c -> trial.put(new Conditions(c.getPropertyId(), c.getPropertyClass(), resolved.get(c.getPropertyId()))));
            LendingEngine.firstDue(trial, today);
            ProductCondition insProp = version.getConditions().stream()
                    .filter(c -> c.getPropertyClass() == PropertyClass.INSURANCE).findFirst().orElse(null);
            if (insProp != null) {
                Map<String, String> ins = resolved.get(insProp.getPropertyId());
                if ("true".equals(ins.get("insured"))) {
                    ins.putIfAbsent("insuredCustomerId", r.customerId());
                    customers.requireActive(ins.get("insuredCustomerId"));
                    ins.put("insuranceType", LendingEngine.insuranceType(new Conditions(insProp.getPropertyId(), PropertyClass.INSURANCE, ins)));
                }
                LendingEngine.validateInsurance(new Conditions(insProp.getPropertyId(), PropertyClass.INSURANCE, ins), amount);
            }
        }

        Arrangement arr = new Arrangement(ids.reference("AA"), product.getId(), version.getVersionNo(), group.getId(), line,
                r.customerId(), currency);
        arr.setSettlementAccount(settlement);
        arr.setAmount(amount);
        arr.setTermMonths(term);
        arr.markInput(user);
        arrangements.save(arr);

        ArrangementActivity act = new ArrangementActivity(ids.reference("ACT"), arr.getArrangementId(), ActivityType.NEW, today,
                Map.of("productId", product.getId(), "productVersion", String.valueOf(version.getVersionNo())));
        act.markInput(user);
        activities.save(act);

        for (ProductCondition pc : version.getConditions()) {
            conditions.add(arr.getArrangementId(), pc.getPropertyId(), pc.getPropertyClass(), today, act.getReference(),
                    resolved.get(pc.getPropertyId()));
        }
        return act;
    }

    private void checkSettlement(String number, String customerId, String currency) {
        Account s = accounts.get(number);
        if (!customerId.equals(s.getCustomerId())) throw BusinessException.badRequest("Settlement account must belong to the customer");
        if (s.getRecordStatus() != RecordStatus.LIVE
                || (s.getCategory() != AccountCategory.CURRENT && s.getCategory() != AccountCategory.SAVINGS)) {
            throw BusinessException.badRequest("Settlement account must be a live current or savings account");
        }
        if (!s.getCurrency().equals(currency)) throw BusinessException.badRequest("Settlement account must be in " + currency);
    }

    /**
     * Applies requested values on top of product values. For TERM_AMOUNT, amount and term are always
     * arrangement-specific (checked against min/max instead of negotiation rules).
     */
    private void applyNegotiation(ProductCondition pc, Map<String, String> values, Map<String, String> asked, boolean atNew) {
        PropertyClass cls = pc.getPropertyClass();
        asked.forEach((attr, raw) -> {
            AttrType t = cls.type(attr);
            if (t == null) throw BusinessException.badRequest(pc.getPropertyId() + ": unknown attribute " + attr);
            boolean termAmountFree = atNew && cls == PropertyClass.TERM_AMOUNT && (attr.equals("amount") || attr.equals("termMonths"));
            String rule = pc.getNegotiable().get(attr);
            if (!termAmountFree && rule == null) {
                throw BusinessException.badRequest(pc.getPropertyId() + "." + attr + " is not negotiable on this product");
            }
            String v = t.normalise(pc.getPropertyId() + "." + attr, raw, cls.choices(attr));
            if (v != null && rule != null && !rule.equals("*") && t.isNumeric()) {
                String[] mm = rule.split("\\.\\.", -1);
                within(pc.getPropertyId() + "." + attr, new BigDecimal(v),
                        mm[0].isEmpty() ? null : new BigDecimal(mm[0]), mm[1].isEmpty() ? null : new BigDecimal(mm[1]));
            }
            if (v == null) values.remove(attr); else values.put(attr, v);
        });
        catalog.validateClass(cls, pc.getPropertyId(), new Conditions(pc.getPropertyId(), cls, values));
    }

    private static BigDecimal dec(Integer i) { return i == null ? null : BigDecimal.valueOf(i); }

    private static void within(String what, BigDecimal v, BigDecimal min, BigDecimal max) {
        if (min != null && v.compareTo(min) < 0) throw BusinessException.badRequest(what + " " + v.toPlainString() + " is below the minimum " + min.toPlainString());
        if (max != null && v.compareTo(max) > 0) throw BusinessException.badRequest(what + " " + v.toPlainString() + " is above the maximum " + max.toPlainString());
    }

    // ================================================================ other activities

    /** Input of an activity on a live arrangement. It runs only when another user authorises it. */
    public ArrangementActivity input(String arrangementId, ActivityRequest r, String user) {
        Arrangement arr = get(arrangementId);
        ActivityType type = r.activityType();
        if (!type.isUserActivity() || type == ActivityType.NEW) throw BusinessException.badRequest(type + " cannot be input by a user");
        if (!type.allowedFor(arr.getLine())) throw BusinessException.badRequest(type + " is not available for " + arr.getLine());
        if (arr.getRecordStatus() != RecordStatus.LIVE || !arr.isRunning()) {
            throw BusinessException.badRequest("Arrangement " + arrangementId + " is not active (" + arr.getState() + ")");
        }
        if (activities.existsByArrangementIdAndRecordStatus(arrangementId, RecordStatus.UNAUTHORISED)) {
            throw BusinessException.badRequest("Arrangement " + arrangementId + " already has an activity waiting for authorisation");
        }
        Map<String, String> inputs = new LinkedHashMap<>();
        if (r.inputs() != null) inputs.putAll(r.inputs());
        switch (type) {
            case REPAY -> {
                if (inputs.get("amount") != null) {
                    BigDecimal a = new BigDecimal(inputs.get("amount"));
                    if (a.signum() <= 0) throw BusinessException.badRequest("Amount must be positive");
                }
                if (lending.amountDue(arr).signum() == 0) throw BusinessException.badRequest("Nothing is due on " + arrangementId);
            }
            case CHANGE_CONDITION -> {
                if (r.propertyId() == null || r.attributes() == null || r.attributes().isEmpty()) {
                    throw BusinessException.badRequest("propertyId and attributes are required");
                }
                String prop = r.propertyId().toUpperCase();
                ProductCondition pc = productCondition(arr, prop);
                Map<String, String> trial = new LinkedHashMap<>(conditions.onDate(arrangementId, dates.today()).get(prop).values());
                applyNegotiation(pc, trial, r.attributes(), false);
                inputs.put("propertyId", prop);
                r.attributes().forEach((k, v) -> inputs.put("attr." + k, v));
            }
            case CLOSE -> {
                Account a = accounts.get(arr.getAccountNumber());
                if (a.getBalance().signum() != 0) throw BusinessException.badRequest("Account balance must be zero before closure");
            }
            default -> { }
        }
        ArrangementActivity act = new ArrangementActivity(ids.reference("ACT"), arrangementId, type, dates.today(), inputs);
        act.markInput(user);
        return activities.save(act);
    }

    private ProductCondition productCondition(Arrangement arr, String prop) {
        ProductVersion v = catalog.version(arr.getProductId(), arr.getProductVersionNo());
        ProductCondition pc = v.condition(prop);
        if (pc == null) throw BusinessException.badRequest("Arrangement has no property " + prop);
        return pc;
    }

    /** Second user approves; the activity's effect (postings, schedule, conditions) happens now. */
    public ArrangementActivity authorise(String ref, String user) {
        ArrangementActivity act = activity(ref);
        act.markAuthorised(user);
        Arrangement arr = get(act.getArrangementId());
        LocalDate today = dates.today();
        ConditionSet conds = conditions.onDate(arr.getArrangementId(), today);
        String result = switch (act.getActivityType()) {
            case NEW -> {
                arr.markAuthorised(user);
                yield switch (arr.getLine()) {
                    case ACCOUNTS -> accountsEngine.onNew(arr, catalog.group(arr.getGroupId()), conds, user);
                    case LENDING -> lending.onNew(arr, conds, user);
                    case DEPOSITS -> deposits.onNew(arr, conds, user);
                };
            }
            case CHANGE_CONDITION -> changeCondition(arr, act, conds);
            case REPAY -> {
                String a = act.getInputs().get("amount");
                yield lending.repay(arr, a == null ? null : new BigDecimal(a)).toString();
            }
            case PAYOFF -> arr.getLine() == ProductLine.LENDING
                    ? lending.payoff(arr, conds).toString()
                    : deposits.payout(arr, conds, "PAYOFF", ArrangementState.SETTLED);
            case CLOSE -> accountsEngine.close(arr);
            default -> throw BusinessException.badRequest("Unsupported activity " + act.getActivityType());
        };
        act.setResult(result);
        return act;
    }

    private String changeCondition(Arrangement arr, ArrangementActivity act, ConditionSet conds) {
        String prop = act.getInputs().get("propertyId");
        ProductCondition pc = productCondition(arr, prop);
        Map<String, String> asked = new LinkedHashMap<>();
        act.getInputs().forEach((k, v) -> { if (k.startsWith("attr.")) asked.put(k.substring(5), v); });
        Map<String, String> values = new LinkedHashMap<>(conds.get(prop).values());
        applyNegotiation(pc, values, asked, false);
        conditions.add(arr.getArrangementId(), prop, pc.getPropertyClass(), dates.today(), act.getReference(), values);
        ConditionSet updated = conditions.onDate(arr.getArrangementId(), dates.today());
        String extra = "";
        if (arr.getLine() == ProductLine.ACCOUNTS) accountsEngine.sync(arr, updated);
        if (arr.getLine() == ProductLine.LENDING && (pc.getPropertyClass() == PropertyClass.INTEREST
                || pc.getPropertyClass() == PropertyClass.PAYMENT_SCHEDULE)) {
            extra = "; " + lending.reschedule(arr, updated);
        }
        return prop + " changed to " + values + extra;
    }

    public ArrangementActivity reject(String ref, String user) {
        ArrangementActivity act = activity(ref);
        act.markRejected(user);
        if (act.getActivityType() == ActivityType.NEW) {
            Arrangement arr = get(act.getArrangementId());
            arr.markRejected(user);
            arr.setState(ArrangementState.REJECTED);
        }
        return act;
    }

    /**
     * A repayment collected outside the activity screen (for example at a centre meeting), already approved by
     * the batch it belongs to: repays now and records an authorised REPAY activity.
     */
    public LendingEngine.RepaymentResult collect(String arrangementId, BigDecimal amount, String inputter, String authoriser,
                                                 String source) {
        Arrangement arr = get(arrangementId);
        if (arr.getLine() != ProductLine.LENDING || !arr.isRunning()) {
            throw BusinessException.badRequest("Arrangement " + arrangementId + " is not a running loan");
        }
        LendingEngine.RepaymentResult r = lending.repay(arr, amount);
        ArrangementActivity act = new ArrangementActivity(ids.reference("ACT"), arrangementId, ActivityType.REPAY, dates.today(),
                Map.of("amount", amount.toPlainString(), "source", source));
        act.markInput(inputter);
        act.markAuthorised(authoriser);
        act.setResult(r.toString());
        activities.save(act);
        return r;
    }

    /**
     * What a running loan costs the borrower per month: its next unpaid instalment converted to a monthly amount
     * (weekly x 52/12, fortnightly x 26/12). Zero when nothing is left to pay.
     */
    @Transactional(readOnly = true)
    public BigDecimal monthlyRepayment(String arrangementId) {
        Arrangement arr = get(arrangementId);
        if (arr.getLine() != ProductLine.LENDING || !arr.isRunning()) return BigDecimal.ZERO;
        return installments.findByArrangementIdAndStatusInOrderByNumberAsc(arrangementId, LendingEngine.UNPAID).stream()
                .filter(i -> !i.getDueDate().isBefore(dates.today())).findFirst()
                .map(i -> LendingEngine.frequency(conditions.onDate(arrangementId, dates.today())).monthlyEquivalent(i.totalDue()))
                .orElse(BigDecimal.ZERO);
    }

    /** Amount due today on a loan (all unpaid instalments whose due date has arrived). */
    @Transactional(readOnly = true)
    public BigDecimal amountDue(String arrangementId) {
        return lending.amountDue(get(arrangementId));
    }

    // ================================================================ close of business

    /** Records a system activity that is authorised straight away. */
    private void systemActivity(Arrangement arr, ActivityType type, String result) {
        ArrangementActivity act = new ArrangementActivity(ids.reference("ACT"), arr.getArrangementId(), type, dates.today(), Map.of());
        act.markInput(AccountService.SYSTEM_USER);
        act.markAuthorised("COB");
        act.setResult(result);
        activities.save(act);
    }

    public Map<String, Object> closeOfBusiness(LocalDate date) {
        // 1. Daily interest accruals, before anything falls due or matures today
        int accrued = 0;
        for (Arrangement l : arrangements.findByLineAndStateIn(ProductLine.LENDING, EnumSet.of(ArrangementState.ACTIVE, ArrangementState.OVERDUE))) {
            if (l.getRecordStatus() != RecordStatus.LIVE) continue;
            lending.accrue(l, date);
            accrued++;
        }
        for (Arrangement d : arrangements.findByLineAndStateIn(ProductLine.DEPOSITS, EnumSet.of(ArrangementState.ACTIVE))) {
            if (d.getRecordStatus() != RecordStatus.LIVE) continue;
            deposits.accrue(d, conditions.onDate(d.getArrangementId(), date), date);
            accrued++;
        }
        List<String> collected = lending.processDue(date, this::get);
        for (String line : collected) {
            String id = line.substring(0, line.indexOf(' '));
            systemActivity(get(id), ActivityType.COLLECT, line);
        }
        int matured = 0;
        for (Arrangement d : arrangements.findByLineAndStateInAndMaturityDateLessThanEqual(ProductLine.DEPOSITS,
                EnumSet.of(ArrangementState.ACTIVE), date)) {
            if (d.getRecordStatus() != RecordStatus.LIVE) continue;
            String res = deposits.payout(d, conditions.onDate(d.getArrangementId(), date), "MATURITY", ArrangementState.MATURED);
            systemActivity(d, ActivityType.MATURE, res);
            matured++;
        }
        return Map.of("arrangementsAccrued", accrued, "loansProcessed", collected.size(), "depositsMatured", matured);
    }

    // ================================================================ enquiries

    @Transactional(readOnly = true)
    public Arrangement get(String id) {
        return arrangements.findById(id).orElseThrow(() -> BusinessException.notFound("Arrangement", id));
    }

    @Transactional(readOnly = true)
    public ArrangementActivity activity(String ref) {
        return activities.findById(ref).orElseThrow(() -> BusinessException.notFound("Activity", ref));
    }

    @Transactional(readOnly = true)
    public List<Arrangement> list(String customerId) {
        return customerId == null ? arrangements.findAllByOrderByArrangementIdDesc() : arrangements.findByCustomerId(customerId);
    }

    @Transactional(readOnly = true)
    public List<ArrangementActivity> activities(String arrangementId) {
        return activities.findByArrangementIdOrderByReferenceAsc(arrangementId);
    }

    @Transactional(readOnly = true)
    public List<ArrangementActivity> pending() {
        return activities.findByRecordStatusOrderByReferenceAsc(RecordStatus.UNAUTHORISED);
    }

    @Transactional(readOnly = true)
    public Map<String, Map<String, String>> currentConditions(String arrangementId) {
        get(arrangementId);
        Map<String, Map<String, String>> out = new LinkedHashMap<>();
        conditions.onDate(arrangementId, dates.today()).all().forEach(c -> out.put(c.propertyId(), c.values()));
        return out;
    }

    @Transactional(readOnly = true)
    public List<ArrangementCondition> conditionHistory(String arrangementId) {
        return conditions.history(arrangementId);
    }

    @Transactional(readOnly = true)
    public List<Installment> schedule(String arrangementId) {
        get(arrangementId);
        return installments.findByArrangementIdOrderByNumberAsc(arrangementId);
    }

    /** Schedule preview from a product's current conditions, before booking. */
    @Transactional(readOnly = true)
    public List<Installment> preview(String productId, BigDecimal amount, int months, BigDecimal rate) {
        ProductVersion v = catalog.effective(productId, dates.today());
        ConditionSet set = new ConditionSet();
        v.getConditions().forEach(c -> set.put(new Conditions(c.getPropertyId(), c.getPropertyClass(), c.getAttributes())));
        BigDecimal r = rate != null ? rate : LendingEngine.rate(set);
        LocalDate today = dates.today();
        return ScheduleCalculator.build("PREVIEW", amount, r, LendingEngine.instalments(set, months),
                LendingEngine.firstDue(set, today), LendingEngine.frequency(set), LendingEngine.scheduleType(set), 1);
    }
}
