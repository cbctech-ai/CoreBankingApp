package com.corebank.accounting;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Exchange rate of one currency against the local currency, from an effective date:
 * midRate = local-currency units per one unit of the currency. Customer deals use the mid rate
 * widened by spreadPercent (the bank buys below mid and sells above it).
 */
@Entity
@Table(indexes = @Index(columnList = "currency,effectiveDate"))
public class FxRate {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 3)
    private String currency;
    @Column(nullable = false)
    private LocalDate effectiveDate;
    @Column(precision = 19, scale = 8, nullable = false)
    private BigDecimal midRate;
    @Column(precision = 9, scale = 4, nullable = false)
    private BigDecimal spreadPercent = BigDecimal.ZERO;
    private String inputter;
    private LocalDateTime inputTime;

    protected FxRate() {}

    public FxRate(String currency, LocalDate effectiveDate, BigDecimal midRate, BigDecimal spreadPercent, String inputter) {
        this.currency = currency;
        this.effectiveDate = effectiveDate;
        this.midRate = midRate;
        this.spreadPercent = spreadPercent == null ? BigDecimal.ZERO : spreadPercent;
        this.inputter = inputter;
        this.inputTime = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public String getCurrency() { return currency; }
    public LocalDate getEffectiveDate() { return effectiveDate; }
    public BigDecimal getMidRate() { return midRate; }
    public BigDecimal getSpreadPercent() { return spreadPercent; }
    public String getInputter() { return inputter; }
    public LocalDateTime getInputTime() { return inputTime; }
}
