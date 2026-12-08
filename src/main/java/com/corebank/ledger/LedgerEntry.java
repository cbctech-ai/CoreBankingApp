package com.corebank.ledger;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One debit or credit line. ACCOUNT entries move a customer or internal account balance;
 * PL entries move a profit-and-loss category. Every posting is balanced across both kinds.
 */
@Entity
@Table(indexes = {@Index(columnList = "accountNumber"), @Index(columnList = "transactionRef"),
        @Index(columnList = "eventRef"), @Index(columnList = "bookingDate")})
public class LedgerEntry {

    public enum Side { DEBIT, CREDIT }
    public enum EntryType { ACCOUNT, PL }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 40)
    private String transactionRef;

    /** Accounting event that produced this entry. */
    @Column(length = 30)
    private String eventRef;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private EntryType entryType = EntryType.ACCOUNT;

    @Column(length = 30)
    private String accountNumber;

    @Column(length = 20)
    private String plCategory;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Side side;

    @Column(precision = 19, scale = 2, nullable = false)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    /** Amount in local currency (equal to amount for local-currency entries). */
    @Column(precision = 19, scale = 2)
    private BigDecimal amountLcy;

    @Column(precision = 19, scale = 8)
    private BigDecimal exchangeRate = BigDecimal.ONE;

    @Column(length = 10)
    private String transactionCode;

    private LocalDate bookingDate;
    private LocalDate valueDate;
    private LocalDateTime systemTime;
    private String narrative;

    /** True for entries that reverse an earlier event. */
    private boolean reversal;

    @Column(precision = 19, scale = 2)
    private BigDecimal balanceAfter;

    protected LedgerEntry() {}

    public LedgerEntry(String transactionRef, String eventRef, EntryType entryType, String accountNumber, String plCategory,
                       Side side, BigDecimal amount, String currency, BigDecimal amountLcy, BigDecimal exchangeRate,
                       String transactionCode, LocalDate bookingDate, LocalDate valueDate, String narrative,
                       boolean reversal, BigDecimal balanceAfter) {
        this.transactionRef = transactionRef;
        this.eventRef = eventRef;
        this.entryType = entryType;
        this.accountNumber = accountNumber;
        this.plCategory = plCategory;
        this.side = side;
        this.amount = amount;
        this.currency = currency;
        this.amountLcy = amountLcy;
        this.exchangeRate = exchangeRate;
        this.transactionCode = transactionCode;
        this.bookingDate = bookingDate;
        this.valueDate = valueDate;
        this.systemTime = LocalDateTime.now();
        this.narrative = narrative;
        this.reversal = reversal;
        this.balanceAfter = balanceAfter;
    }

    public Long getId() { return id; }
    public String getTransactionRef() { return transactionRef; }
    public String getEventRef() { return eventRef; }
    public EntryType getEntryType() { return entryType; }
    public String getAccountNumber() { return accountNumber; }
    public String getPlCategory() { return plCategory; }
    public Side getSide() { return side; }
    public BigDecimal getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public BigDecimal getAmountLcy() { return amountLcy; }
    public BigDecimal getExchangeRate() { return exchangeRate; }
    public String getTransactionCode() { return transactionCode; }
    public LocalDate getBookingDate() { return bookingDate; }
    public LocalDate getValueDate() { return valueDate; }
    public LocalDateTime getSystemTime() { return systemTime; }
    public String getNarrative() { return narrative; }
    public boolean isReversal() { return reversal; }
    public BigDecimal getBalanceAfter() { return balanceAfter; }

    /** Signed amount: credits positive, debits negative. */
    public BigDecimal signed() { return side == Side.CREDIT ? amount : amount.negate(); }
}
