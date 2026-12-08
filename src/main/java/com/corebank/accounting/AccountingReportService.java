package com.corebank.accounting;

import com.corebank.account.Account;
import com.corebank.account.AccountService;
import com.corebank.ledger.LedgerService;
import com.corebank.ledger.PlBalance;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

/** Trial balance, GL balances, balance sheet and P&L, consolidated per currency. */
@Service
@Transactional(readOnly = true)
public class AccountingReportService {

    public static final String UNMAPPED = "UNMAPPED";

    private final AccountService accounts;
    private final LedgerService ledger;
    private final GlLineRepository glLines;
    private final GlMappingRepository mappings;
    private final PlCategoryRepository plCategories;

    public AccountingReportService(AccountService accounts, LedgerService ledger, GlLineRepository glLines,
                                   GlMappingRepository mappings, PlCategoryRepository plCategories) {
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
            totals.merge(a.getCurrency(), a.getBalance(), BigDecimal::add);
        }
        for (PlBalance p : ledger.plBalances()) {
            String desc = plCategories.findById(p.getPlCategory()).map(PlCategory::getDescription).orElse(p.getPlCategory());
            rows.add(row("PL", p.getPlCategory(), desc, p.getCurrency(), p.getBalance(), glLineForPl(p.getPlCategory())));
            totals.merge(p.getCurrency(), p.getBalance(), BigDecimal::add);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("lines", rows);
        out.put("totalsByCurrency", totals);
        out.put("balanced", totals.values().stream().allMatch(t -> t.signum() == 0));
        return out;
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
        List<Map<String, Object>> gl = glBalances().stream().filter(r -> currency.equals(r.get("currency"))).toList();
        BigDecimal assets = sum(gl, GlLine.Type.ASSET), liabilities = sum(gl, GlLine.Type.LIABILITY),
                equity = sum(gl, GlLine.Type.EQUITY), income = sum(gl, GlLine.Type.INCOME), expense = sum(gl, GlLine.Type.EXPENSE);
        BigDecimal profit = income.subtract(expense);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("currency", currency);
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
        List<Map<String, Object>> gl = glBalances().stream().filter(r -> currency.equals(r.get("currency"))).toList();
        BigDecimal income = sum(gl, GlLine.Type.INCOME), expense = sum(gl, GlLine.Type.EXPENSE);
        List<Map<String, Object>> categories = new ArrayList<>();
        for (PlBalance p : ledger.plBalances()) {
            if (!p.getCurrency().equals(currency)) continue;
            PlCategory c = plCategories.findById(p.getPlCategory()).orElse(null);
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("plCategory", p.getPlCategory());
            r.put("description", c == null ? p.getPlCategory() : c.getDescription());
            r.put("type", c == null ? null : c.getType());
            r.put("amount", c != null && c.getType() == PlCategory.Type.EXPENSE ? p.getBalance().negate() : p.getBalance());
            categories.add(r);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("currency", currency);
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
