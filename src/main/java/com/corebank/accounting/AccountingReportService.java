package com.corebank.accounting;

import com.corebank.account.Account;
import com.corebank.account.AccountService;
import com.corebank.ledger.LedgerService;
import com.corebank.ledger.PlBalance;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

/**
 * Trial balance, GL balances, balance sheet and P&L, per currency, or consolidated (currency ALL) in local currency
 * at today's mid rates.
 */
@Service
@Transactional(readOnly = true)
public class AccountingReportService {

    public static final String UNMAPPED = "UNMAPPED";

    private final AccountService accounts;
    private final LedgerService ledger;
    private final GlLineRepository glLines;
    private final GlMappingRepository mappings;
    private final PlCategoryRepository plCategories;
    private final FxService fx;
    private final com.corebank.common.BankDateService dates;

    public AccountingReportService(AccountService accounts, LedgerService ledger, GlLineRepository glLines,
                                   GlMappingRepository mappings, PlCategoryRepository plCategories, FxService fx,
                                   com.corebank.common.BankDateService dates) {
        this.fx = fx;
        this.dates = dates;
        this.accounts = accounts;
        this.ledger = ledger;
        this.glLines = glLines;
        this.mappings = mappings;
        this.plCategories = plCategories;
    }

    /** GL line for an account: product group, then internal code, then account category; debit line if overdrawn. */
    public String glLineFor(Account a) {
        Optional<GlMapping> m = Optional.empty();
        if (a.getProductGroup() != null) m = mappings.findBySourceTypeAndSourceKey(GlMapping.SourceType.PRODUCT_GROUP, a.getProductGroup());
        if (m.isEmpty() && a.getInternalCode() != null) m = mappings.findBySourceTypeAndSourceKey(GlMapping.SourceType.INTERNAL_CODE, a.getInternalCode());
        if (m.isEmpty()) m = mappings.findBySourceTypeAndSourceKey(GlMapping.SourceType.ACCOUNT_CATEGORY, a.getCategory().name());
        if (m.isEmpty()) return UNMAPPED;
        if (a.getBalance().signum() < 0 && m.get().getDebitGlLine() != null) return m.get().getDebitGlLine();
        return m.get().getGlLine();
    }

    public String glLineForPl(String plCategory) {
        return mappings.findBySourceTypeAndSourceKey(GlMapping.SourceType.PL_CATEGORY, plCategory)
                .map(GlMapping::getGlLine).orElse(UNMAPPED);
    }

    /** Every account and P&L balance; per currency the signed total must be zero. */
    public Map<String, Object> trialBalance() {
        List<Map<String, Object>> rows = new ArrayList<>();
        Map<String, BigDecimal> totals = new TreeMap<>();
        for (Account a : accounts.list()) {
            if (a.getBalance().signum() == 0 && a.getCategory() != com.corebank.account.AccountCategory.INTERNAL) continue;
            rows.add(row("ACCOUNT", a.getAccountNumber(), a.getTitle(), a.getCurrency(), a.getBalance(), glLineFor(a)));
            rows.get(rows.size() - 1).put("balanceLcy", lcy(a.getBalance(), a.getCurrency()));
            totals.merge(a.getCurrency(), a.getBalance(), BigDecimal::add);
        }
        for (PlBalance p : ledger.plBalances()) {
            String desc = plCategories.findById(p.getPlCategory()).map(PlCategory::getDescription).orElse(p.getPlCategory());
            rows.add(row("PL", p.getPlCategory(), desc, p.getCurrency(), p.getBalance(), glLineForPl(p.getPlCategory())));
            rows.get(rows.size() - 1).put("balanceLcy", lcy(p.getBalance(), p.getCurrency()));
            totals.merge(p.getCurrency(), p.getBalance(), BigDecimal::add);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("lines", rows);
        out.put("totalsByCurrency", totals);
        out.put("balanced", totals.values().stream().allMatch(t -> t.signum() == 0));
        return out;
    }

    private BigDecimal lcy(BigDecimal amount, String currency) {
        return fx.hasRate(currency, dates.today()) ? fx.toLcy(amount, currency, dates.today()) : null;
    }

    public static final String ALL = "ALL";

    /** GL balances of one currency, or of all currencies in local currency when currency is ALL. */
    private List<Map<String, Object>> glRows(String currency) {
        if (!ALL.equals(currency)) return glBalances().stream().filter(r -> currency.equals(r.get("currency"))).toList();
        Map<String, Map<String, Object>> byLine = new LinkedHashMap<>();
        for (Map<String, Object> r : glBalances()) {
            Map<String, Object> agg = byLine.computeIfAbsent((String) r.get("glLine"), k -> {
                Map<String, Object> m = new LinkedHashMap<>(r);
                m.put("currency", fx.localCurrency());
                m.put("amount", BigDecimal.ZERO);
                return m;
            });
            agg.put("amount", ((BigDecimal) agg.get("amount")).add(fx.toLcy((BigDecimal) r.get("amount"), (String) r.get("currency"), dates.today())));
        }
        return new ArrayList<>(byLine.values());
    }

    private static Map<String, Object> row(String kind, String key, String title, String ccy, BigDecimal bal, String gl) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("kind", kind);
        r.put("key", key);
        r.put("title", title);
        r.put("currency", ccy);
        r.put("balance", bal);
        r.put("glLine", gl);
        return r;
    }

    /**
     * Balance per GL line and currency, shown in the line's natural sign:
     * assets and expenses as debit balances, liabilities, equity and income as credit balances.
     */
    public List<Map<String, Object>> glBalances() {
        Map<String, Map<String, BigDecimal>> signed = new TreeMap<>();
        for (Account a : accounts.list()) {
            if (a.getBalance().signum() == 0) continue;
            signed.computeIfAbsent(glLineFor(a), k -> new TreeMap<>()).merge(a.getCurrency(), a.getBalance(), BigDecimal::add);
        }
        for (PlBalance p : ledger.plBalances()) {
            if (p.getBalance().signum() == 0) continue;
            signed.computeIfAbsent(glLineForPl(p.getPlCategory()), k -> new TreeMap<>()).merge(p.getCurrency(), p.getBalance(), BigDecimal::add);
        }
        Map<String, GlLine> lines = new HashMap<>();
        glLines.findAll().forEach(l -> lines.put(l.getId(), l));
        List<Map<String, Object>> out = new ArrayList<>();
        signed.forEach((lineId, byCcy) -> byCcy.forEach((ccy, bal) -> {
            GlLine line = lines.get(lineId);
            GlLine.Type type = line == null ? null : line.getType();
            boolean debitNature = type == GlLine.Type.ASSET || type == GlLine.Type.EXPENSE;
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("glLine", lineId);
            r.put("description", line == null ? "Not mapped to a GL line" : line.getDescription());
            r.put("type", type);
            r.put("sortOrder", line == null ? 99999 : line.getSortOrder());
            r.put("currency", ccy);
            r.put("amount", debitNature ? bal.negate() : bal);
            out.add(r);
        }));
        out.sort(Comparator.comparingInt((Map<String, Object> r) -> (int) r.get("sortOrder")).thenComparing(r -> (String) r.get("currency")));
        return out;
    }

    /** Balance sheet for one currency. Current-period profit is shown under equity, so assets = liabilities + equity. */
    public Map<String, Object> balanceSheet(String currency) {
        List<Map<String, Object>> gl = glRows(currency);
        BigDecimal assets = sum(gl, GlLine.Type.ASSET), liabilities = sum(gl, GlLine.Type.LIABILITY),
                equity = sum(gl, GlLine.Type.EQUITY), income = sum(gl, GlLine.Type.INCOME), expense = sum(gl, GlLine.Type.EXPENSE);
        BigDecimal profit = income.subtract(expense);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("currency", currency);
        if (ALL.equals(currency)) out.put("reportingCurrency", fx.localCurrency());
        out.put("assets", gl.stream().filter(r -> r.get("type") == GlLine.Type.ASSET).toList());
        out.put("liabilities", gl.stream().filter(r -> r.get("type") == GlLine.Type.LIABILITY).toList());
        out.put("equity", gl.stream().filter(r -> r.get("type") == GlLine.Type.EQUITY).toList());
        out.put("unmapped", gl.stream().filter(r -> r.get("type") == null).toList());
        out.put("totalAssets", assets);
        out.put("totalLiabilities", liabilities);
        out.put("currentPeriodProfit", profit);
        out.put("totalEquity", equity.add(profit));
        out.put("balanced", assets.compareTo(liabilities.add(equity).add(profit)) == 0);
        return out;
    }

    public Map<String, Object> profitAndLoss(String currency) {
        List<Map<String, Object>> gl = glRows(currency);
        BigDecimal income = sum(gl, GlLine.Type.INCOME), expense = sum(gl, GlLine.Type.EXPENSE);
        boolean all = ALL.equals(currency);
        Map<String, Map<String, Object>> cats = new LinkedHashMap<>();
        for (PlBalance p : ledger.plBalances()) {
            if (!all && !p.getCurrency().equals(currency)) continue;
            PlCategory c = plCategories.findById(p.getPlCategory()).orElse(null);
            BigDecimal bal = all ? fx.toLcy(p.getBalance(), p.getCurrency(), dates.today()) : p.getBalance();
            BigDecimal shown = c != null && c.getType() == PlCategory.Type.EXPENSE ? bal.negate() : bal;
            Map<String, Object> r = cats.get(p.getPlCategory());
            if (r == null) {
                r = new LinkedHashMap<>();
                r.put("plCategory", p.getPlCategory());
                r.put("description", c == null ? p.getPlCategory() : c.getDescription());
                r.put("type", c == null ? null : c.getType());
                r.put("amount", BigDecimal.ZERO);
                cats.put(p.getPlCategory(), r);
            }
            r.put("amount", ((BigDecimal) r.get("amount")).add(shown));
        }
        List<Map<String, Object>> categories = new ArrayList<>(cats.values());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("currency", currency);
        if (all) out.put("reportingCurrency", fx.localCurrency());
        out.put("income", gl.stream().filter(r -> r.get("type") == GlLine.Type.INCOME).toList());
        out.put("expense", gl.stream().filter(r -> r.get("type") == GlLine.Type.EXPENSE).toList());
        out.put("byCategory", categories);
        out.put("totalIncome", income);
        out.put("totalExpense", expense);
        out.put("netProfit", income.subtract(expense));
        return out;
    }

    private static BigDecimal sum(List<Map<String, Object>> gl, GlLine.Type type) {
        return gl.stream().filter(r -> r.get("type") == type).map(r -> (BigDecimal) r.get("amount")).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
