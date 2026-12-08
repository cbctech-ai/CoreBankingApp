package com.corebank.ledger;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** One debit or credit line. Every posting writes at least two lines whose debits equal credits. */
@Entity
@Table(indexes = {@Index(columnList = "accountNumber"), @Index(columnList = "transactionRef")})
public class LedgerEntry {

    public enum Side { DEBIT, CREDIT }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 30)
    private String transactionRef;

    @Column(nullable = false, length = 30)
    private String accountNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Side side;

    @Column(precision = 19, scale = 2, nullable = false)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    private LocalDate bookingDate;
    private LocalDateTime systemTime;
    private String narrative;

    @Column(precision = 19, scale = 2)
    private BigDecimal balanceAfter;

    protected LedgerEntry() {}

    public LedgerEntry(String transactionRef, String accountNumber, Side side, BigDecimal amount, String currency,
                       LocalDate bookingDate, String narrative, BigDecimal balanceAfter) {
        this.transactionRef = transactionRef;
        this.accountNumber = accountNumber;
        this.side = side;
        this.amount = amount;
        this.currency = currency;
        this.bookingDate = bookingDate;
        this.systemTime = LocalDateTime.now();
        this.narrative = narrative;
        this.balanceAfter = balanceAfter;
    }

    public Long getId() { return id; }
    public String getTransactionRef() { return transactionRef; }
    public String getAccountNumber() { return accountNumber; }
    public Side getSide() { return side; }
    public BigDecimal getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public LocalDate getBookingDate() { return bookingDate; }
    public LocalDateTime getSystemTime() { return systemTime; }
    public String getNarrative() { return narrative; }
    public BigDecimal getBalanceAfter() { return balanceAfter; }
}
