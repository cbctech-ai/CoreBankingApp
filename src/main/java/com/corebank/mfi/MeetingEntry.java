package com.corebank.mfi;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.math.BigDecimal;

/** One loan's line on a centre meeting's collection sheet. */
@Embeddable
public class MeetingEntry {

    @Column(length = 20) private String groupId;
    @Column(length = 20) private String customerId;
    @Column(length = 30) private String arrangementId;
    @Column(length = 20) private String savingsAccount;
    @Column(precision = 19, scale = 2) private BigDecimal due = BigDecimal.ZERO;
    @Column(precision = 19, scale = 2) private BigDecimal collected = BigDecimal.ZERO;
    /** Part of the collection applied to the loan; the rest stays in the member's savings. */
    @Column(precision = 19, scale = 2) private BigDecimal repaid = BigDecimal.ZERO;
    @Column(precision = 19, scale = 2) private BigDecimal toSavings = BigDecimal.ZERO;
    private boolean attended;
    @Column(length = 400) private String result;

    protected MeetingEntry() {}

    public MeetingEntry(String groupId, String customerId, String arrangementId, String savingsAccount, BigDecimal due) {
        this.groupId = groupId;
        this.customerId = customerId;
        this.arrangementId = arrangementId;
        this.savingsAccount = savingsAccount;
        this.due = due;
    }

    public String getGroupId() { return groupId; }
    public String getCustomerId() { return customerId; }
    public String getArrangementId() { return arrangementId; }
    public String getSavingsAccount() { return savingsAccount; }
    public BigDecimal getDue() { return due; }
    public BigDecimal getCollected() { return collected; }
    public void setCollected(BigDecimal collected) { this.collected = collected; }
    public BigDecimal getRepaid() { return repaid; }
    public void setRepaid(BigDecimal repaid) { this.repaid = repaid; }
    public BigDecimal getToSavings() { return toSavings; }
    public void setToSavings(BigDecimal toSavings) { this.toSavings = toSavings; }
    public boolean isAttended() { return attended; }
    public void setAttended(boolean attended) { this.attended = attended; }
    public String getResult() { return result; }
    public void setResult(String result) { this.result = result; }
}
