package com.corebank.mfi;

import jakarta.persistence.*;

import java.math.BigDecimal;

/**
 * Microfinance limits, one record for the institution. Defaults follow the RBI microfinance framework
 * (household income up to 3 lakh a year, loan repayments up to 50% of monthly household income) and the
 * MFIN guardrails (at most 3 lenders, total microfinance debt up to 2 lakh). Set a limit to 0 to switch it off.
 */
@Entity
public class MfiParameters {

    public static final String ID = "MFI";

    @Id
    @Column(length = 10)
    private String id = ID;

    @Column(precision = 19, scale = 2) private BigDecimal maxHouseholdIncome = new BigDecimal("300000");
    @Column(precision = 7, scale = 2) private BigDecimal maxRepaymentToIncomePct = new BigDecimal("50");
    private int maxLenders = 3;
    @Column(precision = 19, scale = 2) private BigDecimal maxIndebtedness = new BigDecimal("200000");
    private int jlgMinMembers = 4;
    private int jlgMaxMembers = 10;
    private int shgMinMembers = 10;
    private int shgMaxMembers = 20;

    public MfiParameters() {}

    public int minMembers(BorrowerGroup.GroupType t) { return t == BorrowerGroup.GroupType.JLG ? jlgMinMembers : shgMinMembers; }
    public int maxMembers(BorrowerGroup.GroupType t) { return t == BorrowerGroup.GroupType.JLG ? jlgMaxMembers : shgMaxMembers; }

    public String getId() { return id; }
    public BigDecimal getMaxHouseholdIncome() { return maxHouseholdIncome; }
    public void setMaxHouseholdIncome(BigDecimal v) { this.maxHouseholdIncome = v; }
    public BigDecimal getMaxRepaymentToIncomePct() { return maxRepaymentToIncomePct; }
    public void setMaxRepaymentToIncomePct(BigDecimal v) { this.maxRepaymentToIncomePct = v; }
    public int getMaxLenders() { return maxLenders; }
    public void setMaxLenders(int v) { this.maxLenders = v; }
    public BigDecimal getMaxIndebtedness() { return maxIndebtedness; }
    public void setMaxIndebtedness(BigDecimal v) { this.maxIndebtedness = v; }
    public int getJlgMinMembers() { return jlgMinMembers; }
    public void setJlgMinMembers(int v) { this.jlgMinMembers = v; }
    public int getJlgMaxMembers() { return jlgMaxMembers; }
    public void setJlgMaxMembers(int v) { this.jlgMaxMembers = v; }
    public int getShgMinMembers() { return shgMinMembers; }
    public void setShgMinMembers(int v) { this.shgMinMembers = v; }
    public int getShgMaxMembers() { return shgMaxMembers; }
    public void setShgMaxMembers(int v) { this.shgMaxMembers = v; }
}
