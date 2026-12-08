package com.corebank.accounting;

import jakarta.persistence.*;

/**
 * Maps a source to a GL line. Most specific wins for an account: PRODUCT_GROUP, then INTERNAL_CODE, then
 * ACCOUNT_CATEGORY. debitGlLine (optional) is used when the account has a debit balance, for example an
 * overdrawn current account shown as an asset.
 */
@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"sourceType", "sourceKey"}))
public class GlMapping {
    public enum SourceType { PRODUCT_GROUP, INTERNAL_CODE, ACCOUNT_CATEGORY, PL_CATEGORY }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SourceType sourceType;
    @Column(nullable = false, length = 40)
    private String sourceKey;
    @Column(nullable = false, length = 20)
    private String glLine;
    @Column(length = 20)
    private String debitGlLine;

    protected GlMapping() {}

    public GlMapping(SourceType sourceType, String sourceKey, String glLine, String debitGlLine) {
        this.sourceType = sourceType;
        this.sourceKey = sourceKey;
        this.glLine = glLine;
        this.debitGlLine = debitGlLine;
    }

    public Long getId() { return id; }
    public SourceType getSourceType() { return sourceType; }
    public String getSourceKey() { return sourceKey; }
    public String getGlLine() { return glLine; }
    public String getDebitGlLine() { return debitGlLine; }
    public void setGlLine(String glLine) { this.glLine = glLine; }
    public void setDebitGlLine(String debitGlLine) { this.debitGlLine = debitGlLine; }
}
