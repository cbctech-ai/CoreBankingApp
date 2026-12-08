package com.corebank.common;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Database-backed sequences for business ids such as customer numbers and account numbers. */
@Component
@Transactional
public class IdGenerator {

    private final IdSequenceRepository repo;

    public IdGenerator(IdSequenceRepository repo) {
        this.repo = repo;
    }

    @Transactional
    public long next(String name, long start) {
        IdSequence s = repo.findWithLockByName(name).orElseGet(() -> repo.saveAndFlush(new IdSequence(name, start)));
        long v = s.getNextValue();
        s.setNextValue(v + 1);
        repo.save(s);
        return v;
    }

    public String customerId() { return String.valueOf(next("CUSTOMER", 100100)); }

    /** 10-digit account number with a mod-11 style check digit as the last digit. */
    public String accountNumber() {
        long base = next("ACCOUNT", 100000001L);
        String body = String.format("%09d", base);
        int sum = 0;
        for (int i = 0; i < body.length(); i++) {
            sum += (body.charAt(i) - '0') * (10 - i);
        }
        return body + (sum % 11 % 10);
    }

    public String reference(String prefix) {
        return prefix + String.format("%08d", next("REF_" + prefix, 1));
    }
}
