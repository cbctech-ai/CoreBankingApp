package com.corebank.mfi;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.math.BigDecimal;

/** One member's part of a group loan. */
@Embeddable
public class GroupLoanShare {

    @Column(length = 20) private String customerId;
    @Column(precision = 19, scale = 2) private BigDecimal amount;
    @Column(length = 20) private String settlementAccount;
    @Column(length = 30) private String arrangementId;
    private String purpose;
    /** Instalment of this loan expressed per month, used in the repayment-to-income check. */
    @Column(precision = 19, scale = 2) private BigDecimal monthlyInstalment;

    protected GroupLoanShare() {}

    public GroupLoanShare(String customerId, BigDecimal amount, String settlementAccount, String purpose) {
        this.customerId = customerId;
        this.amount = amount;
        this.settlementAccount = settlementAccount;
        this.purpose = purpose;
    }

    public String getCustomerId() { return customerId; }
    public BigDecimal getAmount() { return amount; }
    public String getSettlementAccount() { return settlementAccount; }
    public void setSettlementAccount(String settlementAccount) { this.settlementAccount = settlementAccount; }
    public String getArrangementId() { return arrangementId; }
    public void setArrangementId(String arrangementId) { this.arrangementId = arrangementId; }
    public String getPurpose() { return purpose; }
    public BigDecimal getMonthlyInstalment() { return monthlyInstalment; }
    public void setMonthlyInstalment(BigDecimal monthlyInstalment) { this.monthlyInstalment = monthlyInstalment; }
}
