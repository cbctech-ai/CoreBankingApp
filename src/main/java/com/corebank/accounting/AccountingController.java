package com.corebank.accounting;

import com.corebank.common.BankDateService;
import com.corebank.common.BusinessException;
import com.corebank.ledger.LedgerEntry;
import com.corebank.ledger.LedgerService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/accounting")
public class AccountingController {

    private final AccountingService accounting;
    private final AccountingReportService reports;
    private final LedgerService ledger;
    private final TransactionCodeRepository codes;
    private final PlCategoryRepository plCategories;
    private final GlLineRepository glLines;
    private final GlMappingRepository mappings;
    private final BankDateService dates;

    public AccountingController(AccountingService accounting, AccountingReportService reports, LedgerService ledger,
                                TransactionCodeRepository codes, PlCategoryRepository plCategories, GlLineRepository glLines,
                                GlMappingRepository mappings, BankDateService dates) {
        this.accounting = accounting;
        this.reports = reports;
        this.ledger = ledger;
        this.codes = codes;
        this.plCategories = plCategories;
        this.glLines = glLines;
        this.mappings = mappings;
        this.dates = dates;
    }

    // ---------------------------------------------------------------- configuration

    @GetMapping("/transaction-codes") public List<TransactionCode> codes() { return codes.findAll(); }

    @PostMapping("/transaction-codes") @ResponseStatus(HttpStatus.CREATED)
    public TransactionCode addCode(@RequestBody TransactionCodeRequest r) {
        if (codes.existsById(r.code())) throw BusinessException.badRequest("Transaction code " + r.code() + " exists");
        return codes.save(new TransactionCode(r.code(), r.description(), r.debitNarrative(), r.creditNarrative()));
    }

    @GetMapping("/pl-categories") public List<PlCategory> plCategories() { return plCategories.findAll(); }

    @PostMapping("/pl-categories") @ResponseStatus(HttpStatus.CREATED)
    public PlCategory addPl(@RequestBody PlCategoryRequest r) {
        if (plCategories.existsById(r.code())) throw BusinessException.badRequest("P&L category " + r.code() + " exists");
        return plCategories.save(new PlCategory(r.code(), r.description(), r.type()));
    }

    @GetMapping("/gl-lines") public List<GlLine> glLines() { return glLines.findAll(); }

    @PostMapping("/gl-lines") @ResponseStatus(HttpStatus.CREATED)
    public GlLine addGl(@RequestBody GlLineRequest r) {
        if (glLines.existsById(r.id())) throw BusinessException.badRequest("GL line " + r.id() + " exists");
        return glLines.save(new GlLine(r.id(), r.description(), r.type(), r.sortOrder()));
    }

    @GetMapping("/gl-mappings") public List<GlMapping> glMappings() { return mappings.findAll(); }

    /** Creates or replaces the mapping for a source. */
    @PutMapping("/gl-mappings")
    public GlMapping putMapping(@RequestBody GlMappingRequest r) {
        if (!glLines.existsById(r.glLine())) throw BusinessException.badRequest("Unknown GL line " + r.glLine());
        if (r.debitGlLine() != null && !glLines.existsById(r.debitGlLine())) throw BusinessException.badRequest("Unknown GL line " + r.debitGlLine());
        GlMapping m = mappings.findBySourceTypeAndSourceKey(r.sourceType(), r.sourceKey())
                .orElseGet(() -> new GlMapping(r.sourceType(), r.sourceKey(), r.glLine(), r.debitGlLine()));
        m.setGlLine(r.glLine());
        m.setDebitGlLine(r.debitGlLine());
        return mappings.save(m);
    }

    @GetMapping("/rules") public List<AccountingRule> rules() { return accounting.listRules(); }

    /** Replaces the legs of one event type. */
    @PutMapping("/rules/{eventType}")
    public List<AccountingRule> defineRules(@PathVariable String eventType, @RequestBody List<AccountingService.RuleLeg> legs) {
        return accounting.defineRules(eventType, legs);
    }

    // ---------------------------------------------------------------- events and entries

    @GetMapping("/events/{ref}")
    public Map<String, Object> event(@PathVariable String ref) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("event", accounting.get(ref));
        out.put("entries", ledger.byEvent(ref));
        return out;
    }

    @GetMapping("/events")
    public List<AccountingEvent> events(@RequestParam(required = false) String sourceRef,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        if (sourceRef != null) return accounting.bySource(sourceRef);
        return accounting.onDate(date != null ? date : dates.today());
    }

    /** All account and P&L entries booked on a date (default: today's business date). */
    @GetMapping("/journal")
    public List<LedgerEntry> journal(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ledger.journal(date != null ? date : dates.today());
    }

    // ---------------------------------------------------------------- reports

    @GetMapping("/trial-balance") public Map<String, Object> trialBalance() { return reports.trialBalance(); }
    @GetMapping("/gl-balances") public List<Map<String, Object>> glBalances() { return reports.glBalances(); }

    @GetMapping("/balance-sheet")
    public Map<String, Object> balanceSheet(@RequestParam(defaultValue = "${bank.local-currency:USD}") String currency) {
        return reports.balanceSheet(currency.toUpperCase());
    }

    @GetMapping("/profit-and-loss")
    public Map<String, Object> profitAndLoss(@RequestParam(defaultValue = "${bank.local-currency:USD}") String currency) {
        return reports.profitAndLoss(currency.toUpperCase());
    }

    public record TransactionCodeRequest(String code, String description, String debitNarrative, String creditNarrative) {}
    public record PlCategoryRequest(String code, String description, PlCategory.Type type) {}
    public record GlLineRequest(String id, String description, GlLine.Type type, int sortOrder) {}
    public record GlMappingRequest(GlMapping.SourceType sourceType, String sourceKey, String glLine, String debitGlLine) {}
}
