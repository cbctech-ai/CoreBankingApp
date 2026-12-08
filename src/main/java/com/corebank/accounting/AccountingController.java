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
    private final FxService fx;
    private final FxRevaluationService revaluation;

    public AccountingController(AccountingService accounting, AccountingReportService reports, LedgerService ledger,
                                TransactionCodeRepository codes, PlCategoryRepository plCategories, GlLineRepository glLines,
                                GlMappingRepository mappings, BankDateService dates, FxService fx, FxRevaluationService revaluation) {
        this.fx = fx;
        this.revaluation = revaluation;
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

    // ---------------------------------------------------------------- currencies

    @GetMapping("/currencies")
    public Map<String, Object> currencies() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("localCurrency", fx.localCurrency());
        out.put("currencies", fx.currencies());
        return out;
    }

    /** Rates in force today (or on a date). */
    @GetMapping("/fx-rates")
    public List<FxRate> rates(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                              @RequestParam(required = false) String currency) {
        if (currency != null) return fx.history(currency);
        return fx.current(date != null ? date : dates.today());
    }

    @PostMapping("/fx-rates") @ResponseStatus(HttpStatus.CREATED)
    public FxRate setRate(@RequestBody FxRateRequest r, @RequestHeader(value = "X-User", defaultValue = "ANONYMOUS") String user) {
        return fx.setRate(r.currency(), r.effectiveDate(), r.midRate(), r.spreadPercent(), user);
    }

    @GetMapping("/fx-convert")
    public FxService.Conversion convert(@RequestParam java.math.BigDecimal amount, @RequestParam String from, @RequestParam String to,
                                        @RequestParam(defaultValue = "true") boolean customerRate) {
        return fx.convert(amount, from.toUpperCase(), to.toUpperCase(), dates.today(), customerRate);
    }

    @GetMapping("/fx-positions")
    public Map<String, Object> positions() { return revaluation.positions(dates.today()); }

    // ---------------------------------------------------------------- events and entries

    /**
     * Raises an event directly, for a subsystem that has no module of its own here. Rules for the event type must exist.
     * A future valueDate holds it until close of business on that date.
     */
    @PostMapping("/events") @ResponseStatus(HttpStatus.CREATED)
    public AccountingEvent raise(@RequestBody RaiseEventRequest r) {
        if (r.eventType() == null || r.currency() == null) throw BusinessException.badRequest("eventType and currency are required");
        EventRequest.Builder b = EventRequest.of(r.eventType().toUpperCase(), r.currency().toUpperCase())
                .source(r.sourceRef()).narrative(r.narrative()).checkFunds(r.checkFunds()).valueDate(r.valueDate());
        if (r.roles() != null) r.roles().forEach(b::role);
        if (r.amounts() != null) r.amounts().forEach((k, v) -> b.amount(k.toUpperCase(), v,
                r.amountCurrencies() == null ? null : r.amountCurrencies().get(k)));
        AccountingEvent e = accounting.raise(b.build());
        if (e == null) throw BusinessException.badRequest("Every amount is zero: nothing to book");
        return e;
    }

    @PostMapping("/events/{ref}/reverse")
    public AccountingEvent reverse(@PathVariable String ref, @RequestBody(required = false) Map<String, String> body) {
        return accounting.reverse(ref, body == null ? null : body.get("reason"));
    }

    /** Forward-valued events waiting for their value date. */
    @GetMapping("/events/pending")
    public List<AccountingEvent> pending() { return accounting.pending(); }

    /** Balance counting only entries with a value date on or before the date (default today). */
    @GetMapping("/accounts/{accountNumber}/value-dated-balance")
    public Map<String, Object> valueDated(@PathVariable String accountNumber,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        LocalDate d = date != null ? date : dates.today();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("accountNumber", accountNumber);
        out.put("date", d);
        out.put("valueDatedBalance", ledger.valueDatedBalance(accountNumber, d));
        return out;
    }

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

    @PostMapping("/fx-revaluation")
    public Map<String, Object> revalue() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("booked", revaluation.revalue(dates.today()));
        out.putAll(revaluation.positions(dates.today()));
        return out;
    }
    @GetMapping("/gl-balances") public List<Map<String, Object>> glBalances() { return reports.glBalances(); }

    @GetMapping("/balance-sheet")
    public Map<String, Object> balanceSheet(@RequestParam(defaultValue = "${bank.local-currency:USD}") String currency) {
        return reports.balanceSheet(currency.toUpperCase());
    }

    @GetMapping("/profit-and-loss")
    public Map<String, Object> profitAndLoss(@RequestParam(defaultValue = "${bank.local-currency:USD}") String currency) {
        return reports.profitAndLoss(currency.toUpperCase());
    }

    public record FxRateRequest(String currency, java.math.BigDecimal midRate, java.math.BigDecimal spreadPercent, LocalDate effectiveDate) {}
    public record RaiseEventRequest(String eventType, String currency, String sourceRef, String narrative, Map<String, String> roles,
                                    Map<String, java.math.BigDecimal> amounts, Map<String, String> amountCurrencies,
                                    LocalDate valueDate, Boolean checkFunds) {}
    public record TransactionCodeRequest(String code, String description, String debitNarrative, String creditNarrative) {}
    public record PlCategoryRequest(String code, String description, PlCategory.Type type) {}
    public record GlLineRequest(String id, String description, GlLine.Type type, int sortOrder) {}
    public record GlMappingRequest(GlMapping.SourceType sourceType, String sourceKey, String glLine, String debitGlLine) {}
}
