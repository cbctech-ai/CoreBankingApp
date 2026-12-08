package com.corebank.txn;

import com.corebank.common.AuditedRecord;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A teller or funds-transfer instruction. It is posted to the ledger only when authorised. */
@Entity
public class BankTransaction extends AuditedRecord {

    @Id
    @Column(length = 30)
    private String reference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransactionType type;

    @Column(nullable = false, length = 30)
    private String debitAccount;

    @Column(nullable = false, length = 30)
    private String creditAccount;

    @Column(precision = 19, scale = 2, nullable = false)
    private BigDecimal amount;

    @Column(length = 3, nullable = false)
    private String currency;

    @Column(precision = 19, scale = 2, nullable = false)
    private BigDecimal charge = BigDecimal.ZERO;

    private String narrative;
    private LocalDate valueDate;

    /** Cross-currency transfers: what the credit account receives, and the customer rate used. */
    @Column(length = 3)
    private String creditCurrency;
    @Column(precision = 19, scale = 2)
    private BigDecimal creditAmount;
    @Column(precision = 19, scale = 8)
    private BigDecimal exchangeRate;
    private String reversalRef;

    protected BankTransaction() {}

    public BankTransaction(String reference, TransactionType type, String debitAccount, String creditAccount,
                           BigDecimal amount, String currency, String narrative, LocalDate valueDate) {
        this.reference = reference;
        this.type = type;
        this.debitAccount = debitAccount;
        this.creditAccount = creditAccount;
        this.amount = amount;
        this.currency = currency;
        this.narrative = narrative;
        this.valueDate = valueDate;
    }

    public String getReference() { return reference; }
    public TransactionType getType() { return type; }
    public String getDebitAccount() { return debitAccount; }
    public String getCreditAccount() { return creditAccount; }
    public BigDecimal getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public BigDecimal getCharge() { return charge; }
    public void setCharge(BigDecimal charge) { this.charge = charge; }
    public String getNarrative() { return narrative; }
    public LocalDate getValueDate() { return valueDate; }
    public String getReversalRef() { return reversalRef; }
    public String getCreditCurrency() { return creditCurrency; }
    public void setCreditCurrency(String c) { this.creditCurrency = c; }
    public BigDecimal getCreditAmount() { return creditAmount; }
    public void setCreditAmount(BigDecimal a) { this.creditAmount = a; }
    public BigDecimal getExchangeRate() { return exchangeRate; }
    public void setExchangeRate(BigDecimal r) { this.exchangeRate = r; }
    public boolean isCrossCurrency() { return creditCurrency != null && !creditCurrency.equals(currency); }
    public void setReversalRef(String reversalRef) { this.reversalRef = reversalRef; }
}
