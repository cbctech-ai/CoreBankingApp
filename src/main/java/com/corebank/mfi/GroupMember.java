package com.corebank.mfi;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A borrower's membership of a group, with the household assessment the RBI checks use. */
@Entity
@Table(indexes = {@Index(columnList = "groupId"), @Index(columnList = "customerId")})
public class GroupMember {

    public enum Role { LEADER, MEMBER }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 20)
    private String groupId;

    @Column(nullable = false, length = 20)
    private String customerId;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private Role role = Role.MEMBER;

    private boolean active = true;
    private LocalDate joinedOn;
    private LocalDate leftOn;

    /** Annual income of the whole household. */
    @Column(precision = 19, scale = 2) private BigDecimal annualHouseholdIncome;
    /** Monthly repayments the household already makes to other lenders (from the credit bureau). */
    @Column(precision = 19, scale = 2) private BigDecimal monthlyExternalObligations = BigDecimal.ZERO;
    /** Principal the borrower owes other microfinance lenders. */
    @Column(precision = 19, scale = 2) private BigDecimal externalOutstanding = BigDecimal.ZERO;
    /** Number of other microfinance lenders the borrower has loans with. */
    private int otherLenders;
    private LocalDate assessedOn;

    protected GroupMember() {}

    public GroupMember(String groupId, String customerId, LocalDate joinedOn) {
        this.groupId = groupId;
        this.customerId = customerId;
        this.joinedOn = joinedOn;
    }

    public BigDecimal monthlyHouseholdIncome() {
        return annualHouseholdIncome == null ? BigDecimal.ZERO
                : annualHouseholdIncome.divide(BigDecimal.valueOf(12), 2, java.math.RoundingMode.HALF_UP);
    }

    public Long getId() { return id; }
    public String getGroupId() { return groupId; }
    public String getCustomerId() { return customerId; }
    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public LocalDate getJoinedOn() { return joinedOn; }
    public LocalDate getLeftOn() { return leftOn; }
    public void setLeftOn(LocalDate leftOn) { this.leftOn = leftOn; }
    public BigDecimal getAnnualHouseholdIncome() { return annualHouseholdIncome; }
    public void setAnnualHouseholdIncome(BigDecimal v) { this.annualHouseholdIncome = v; }
    public BigDecimal getMonthlyExternalObligations() { return monthlyExternalObligations == null ? BigDecimal.ZERO : monthlyExternalObligations; }
    public void setMonthlyExternalObligations(BigDecimal v) { this.monthlyExternalObligations = v; }
    public BigDecimal getExternalOutstanding() { return externalOutstanding == null ? BigDecimal.ZERO : externalOutstanding; }
    public void setExternalOutstanding(BigDecimal v) { this.externalOutstanding = v; }
    public int getOtherLenders() { return otherLenders; }
    public void setOtherLenders(int otherLenders) { this.otherLenders = otherLenders; }
    public LocalDate getAssessedOn() { return assessedOn; }
    public void setAssessedOn(LocalDate assessedOn) { this.assessedOn = assessedOn; }
}
