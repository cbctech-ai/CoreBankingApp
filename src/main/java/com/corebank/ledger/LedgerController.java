package com.corebank.ledger;

import com.corebank.account.AccountService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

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
}
