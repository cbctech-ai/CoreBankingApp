package com.corebank.common;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@Service
public class BankDateService {

    private final BankDateRepository repo;

    public BankDateService(BankDateRepository repo) {
        this.repo = repo;
    }

    @Transactional
    public BankDate current() {
        return repo.findById("SYSTEM").orElseGet(() -> repo.save(new BankDate(LocalDate.now())));
    }

    public LocalDate today() {
        return current().getToday();
    }

    @Transactional
    public BankDate advance() {
        BankDate d = current();
        d.advance();
        return repo.save(d);
    }
}
