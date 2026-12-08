package com.corebank.account;

import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final AccountService service;

    public AccountController(AccountService service) {
        this.service = service;
    }

    @PostMapping("/{number}/restrict")
    public Account restrict(@PathVariable String number, @RequestParam boolean restricted) {
        return service.setPostingRestriction(number, restricted);
    }

    @GetMapping("/{number}")
    public Account get(@PathVariable String number) {
        return service.get(number);
    }

    @GetMapping
    public List<Account> list(@RequestParam(required = false) String customerId) {
        return customerId == null ? service.list() : service.byCustomer(customerId);
    }
}
