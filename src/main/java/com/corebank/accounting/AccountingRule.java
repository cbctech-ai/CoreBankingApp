package com.corebank.accounting;

import com.corebank.ledger.LedgerEntry;
import jakarta.persistence.*;

/**
 * One leg of the entries an event type produces.
 * target: ROLE:&lt;name&gt; (an account the event supplies, e.g. ROLE:CUSTOMER), INTERNAL:&lt;code&gt;
 * (the bank's internal account in the event currency, e.g. INTERNAL:CASH) or PL:&lt;category&gt;.
 * amountType: which of the event's amounts this leg books (PRINCIPAL, INTEREST, CHARGE, ...). A leg whose
 * amount is missing or zero is skipped.
 */
@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"eventType", "legNo"}))
public class AccountingRule {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 40)
    private String eventType;
    private int legNo;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LedgerEntry.Side side;
    @Column(nullable = false, length = 40)
    private String target;
    @Column(nullable = false, length = 20)
    private String amountType;
    @Column(length = 10)
    private String transactionCode;
    /** Debit legs on customer current/savings accounts check available funds. */
    private boolean checkFunds;

    protected AccountingRule() {}

    public AccountingRule(String eventType, int legNo, LedgerEntry.Side side, String target, String amountType,
                          String transactionCode, boolean checkFunds) {
        this.eventType = eventType;
        this.legNo = legNo;
        this.side = side;
        this.target = target;
        this.amountType = amountType;
        this.transactionCode = transactionCode;
        this.checkFunds = checkFunds;
    }

    public Long getId() { return id; }
    public String getEventType() { return eventType; }
    public int getLegNo() { return legNo; }
    public LedgerEntry.Side getSide() { return side; }
    public String getTarget() { return target; }
    public String getAmountType() { return amountType; }
    public String getTransactionCode() { return transactionCode; }
    public boolean isCheckFunds() { return checkFunds; }
}
