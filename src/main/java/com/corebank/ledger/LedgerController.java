package com.corebank.ledger;

import com.corebank.account.Account;
import com.corebank.account.AccountService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class LedgerController {

    private final LedgerService ledger;
    private final AccountService accounts;

    public LedgerController(LedgerService ledger, AccountService accounts) {
        this.ledger = ledger;
        this.accounts = accounts;
    }

    @GetMapping("/accounts/{number}/statement")
    public List<LedgerEntry> statement(@PathVariable String number,
                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        accounts.get(number);
        return ledger.statement(number, from, to);
    }

    @GetMapping("/ledger/{ref}")
    public List<LedgerEntry> byRef(@PathVariable String ref) {
        return ledger.byRef(ref);
    }

    /** Trial balance: every account's balance, plus the grand total, which must be zero. */
    @GetMapping("/reports/trial-balance")
    public Map<String, Object> trialBalance() {
        Map<String, Object> out = new LinkedHashMap<>();
        List<Map<String, Object>> rows = accounts.list().stream().map((Account a) -> {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("accountNumber", a.getAccountNumber());
            r.put("category", a.getCategory());
            r.put("title", a.getTitle());
            r.put("currency", a.getCurrency());
            r.put("balance", a.getBalance());
            return r;
        }).toList();
        Map<String, BigDecimal> totals = new java.util.TreeMap<>();
        accounts.list().forEach(a -> totals.merge(a.getCurrency(), a.getBalance(), BigDecimal::add));
        out.put("accounts", rows);
        out.put("totalsByCurrency", totals);
        out.put("balanced", totals.values().stream().allMatch(t -> t.signum() == 0));
        return out;
    }
}
