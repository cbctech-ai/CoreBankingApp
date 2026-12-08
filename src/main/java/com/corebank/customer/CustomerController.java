package com.corebank.customer;

import com.corebank.common.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/customers")
public class CustomerController {

    private final CustomerService service;

    public CustomerController(CustomerService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Customer create(@Valid @RequestBody CustomerRequest r,
                           @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return service.create(r, CurrentUser.of(user));
    }

    @PutMapping("/{id}")
    public Customer amend(@PathVariable String id, @Valid @RequestBody CustomerRequest r,
                          @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return service.amend(id, r, CurrentUser.of(user));
    }

    @PostMapping("/{id}/authorise")
    public Customer authorise(@PathVariable String id,
                              @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return service.authorise(id, CurrentUser.of(user));
    }

    @PostMapping("/{id}/reject")
    public Customer reject(@PathVariable String id,
                           @RequestHeader(value = CurrentUser.HEADER, required = false) String user) {
        return service.reject(id, CurrentUser.of(user));
    }

    @GetMapping("/{id}")
    public Customer get(@PathVariable String id) {
        return service.get(id);
    }

    @GetMapping
    public List<Customer> list() {
        return service.list();
    }
}
