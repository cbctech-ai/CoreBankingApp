package com.corebank.common;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

import java.time.LocalDate;

/** Single-row table holding the bank's current business date, moved forward by close of business. */
@Entity
public class BankDate {
    @Id
    private String id = "SYSTEM";
    private LocalDate today;
    private LocalDate lastWorkingDay;

    protected BankDate() {}

    public BankDate(LocalDate today) {
        this.today = today;
        this.lastWorkingDay = today.minusDays(1);
    }

    public String getId() { return id; }
    public LocalDate getToday() { return today; }
    public LocalDate getLastWorkingDay() { return lastWorkingDay; }

    public void advance() {
        this.lastWorkingDay = today;
        this.today = today.plusDays(1);
    }
}
