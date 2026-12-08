package com.corebank.arrangement;

import com.corebank.common.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/arrangements")
public class ArrangementController {

    private final ArrangementService service;

    public ArrangementController(ArrangementService service) {
        this.service = service;
    }

    /** NEW activity: returns the activity, which a second user must authorise. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ArrangementActivity create(@Valid @RequestBody ArrangementRequest r,
                                      @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return service.create(r, CurrentUser.of(user));
    }

    @GetMapping
    public List<Arrangement> list(@RequestParam(required = false) String customerId) {
        return service.list(customerId);
    }

    @GetMapping("/{id}")
    public Arrangement get(@PathVariable String id) {
        return service.get(id);
    }

    @GetMapping("/{id}/conditions")
    public Map<String, Map<String, String>> conditions(@PathVariable String id) {
        return service.currentConditions(id);
    }

    @GetMapping("/{id}/conditions/history")
    public List<ArrangementCondition> conditionHistory(@PathVariable String id) {
        return service.conditionHistory(id);
    }

    @GetMapping("/{id}/schedule")
    public List<Installment> schedule(@PathVariable String id) {
        return service.schedule(id);
    }

    @GetMapping("/{id}/activities")
    public List<ArrangementActivity> activities(@PathVariable String id) {
        return service.activities(id);
    }

    @PostMapping("/{id}/activities")
    @ResponseStatus(HttpStatus.CREATED)
    public ArrangementActivity input(@PathVariable String id, @Valid @RequestBody ActivityRequest r,
                                     @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return service.input(id, r, CurrentUser.of(user));
    }

    @GetMapping("/activities/pending")
    public List<ArrangementActivity> pending() {
        return service.pending();
    }

    @PostMapping("/activities/{ref}/authorise")
    public ArrangementActivity authorise(@PathVariable String ref,
                                         @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return service.authorise(ref, CurrentUser.of(user));
    }

    @PostMapping("/activities/{ref}/reject")
    public ArrangementActivity reject(@PathVariable String ref,
                                      @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return service.reject(ref, CurrentUser.of(user));
    }

    @GetMapping("/preview")
    public List<Installment> preview(@RequestParam String productId, @RequestParam BigDecimal amount,
                                     @RequestParam int months, @RequestParam(required = false) BigDecimal rate) {
        return service.preview(productId, amount, months, rate);
    }
}
