package com.corebank.accounting;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** Classifies every entry (shown on statements), with separate wording for the debit and credit side. */
@Entity
public class TransactionCode {
    @Id
    @Column(length = 10)
    private String code;
    private String description;
    private String debitNarrative;
    private String creditNarrative;

    protected TransactionCode() {}

    public TransactionCode(String code, String description, String debitNarrative, String creditNarrative) {
        this.code = code;
        this.description = description;
        this.debitNarrative = debitNarrative;
        this.creditNarrative = creditNarrative;
    }

    public String getCode() { return code; }
    public String getDescription() { return description; }
    public String getDebitNarrative() { return debitNarrative; }
    public String getCreditNarrative() { return creditNarrative; }
}
