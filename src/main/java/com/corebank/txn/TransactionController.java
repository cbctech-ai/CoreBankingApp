package com.corebank.txn;

import com.corebank.common.CurrentUser;
import com.corebank.common.RecordStatus;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

    private final TransactionService service;

    public TransactionController(TransactionService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BankTransaction input(@Valid @RequestBody TransactionRequest r,
                                 @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return service.input(r, CurrentUser.of(user));
    }

    @PostMapping("/{ref}/authorise")
    public BankTransaction authorise(@PathVariable String ref,
                                     @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return service.authorise(ref, CurrentUser.of(user));
    }

    @PostMapping("/{ref}/reject")
    public BankTransaction reject(@PathVariable String ref,
                                  @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return service.reject(ref, CurrentUser.of(user));
    }

    @PostMapping("/{ref}/reverse")
    public BankTransaction reverse(@PathVariable String ref,
                                   @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return service.reverse(ref, CurrentUser.of(user));
    }

    @GetMapping("/{ref}")
    public BankTransaction get(@PathVariable String ref) {
        return service.get(ref);
    }

    @GetMapping
    public List<BankTransaction> list(@RequestParam(required = false) RecordStatus status) {
        return service.list(status);
    }
}
