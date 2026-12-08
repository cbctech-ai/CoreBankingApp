package com.corebank.mfi;

import com.corebank.arrangement.ScheduleCalculator.Frequency;
import com.corebank.common.AuditedRecord;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * One loan cycle of a group: a share for each borrowing member. When authorised, each share becomes its own
 * lending arrangement (individual liability on the books, joint liability in the group), disbursed to the
 * member's savings account and repaid at the centre's meetings.
 */
@Entity
public class GroupLoan extends AuditedRecord {

    public enum Status { PENDING, DISBURSED, REJECTED }

    @Id
    @Column(length = 20)
    private String id;

    @Column(nullable = false, length = 20) private String groupId;
    @Column(nullable = false, length = 20) private String centreId;
    @Column(nullable = false, length = 40) private String productId;
    @Column(length = 3) private String currency;
    private int termMonths;
    private int instalments;

    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private Frequency frequency;

    private LocalDate firstDueDate;
    /** Negotiated interest rate; null means the product rate. */
    @Column(precision = 9, scale = 4) private BigDecimal rate;
    private int cycle;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private Status status = Status.PENDING;

    private LocalDate disbursedOn;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "group_loan_share", joinColumns = @JoinColumn(name = "group_loan_id"))
    @OrderColumn(name = "line_no")
    private List<GroupLoanShare> shares = new ArrayList<>();

    protected GroupLoan() {}

    public GroupLoan(String id, String groupId, String centreId, String productId, String currency) {
        this.id = id;
        this.groupId = groupId;
        this.centreId = centreId;
        this.productId = productId;
        this.currency = currency;
    }

    public BigDecimal totalAmount() {
        return shares.stream().map(GroupLoanShare::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public String getId() { return id; }
    public String getGroupId() { return groupId; }
    public String getCentreId() { return centreId; }
    public String getProductId() { return productId; }
    public String getCurrency() { return currency; }
    public int getTermMonths() { return termMonths; }
    public void setTermMonths(int termMonths) { this.termMonths = termMonths; }
    public int getInstalments() { return instalments; }
    public void setInstalments(int instalments) { this.instalments = instalments; }
    public Frequency getFrequency() { return frequency; }
    public void setFrequency(Frequency frequency) { this.frequency = frequency; }
    public LocalDate getFirstDueDate() { return firstDueDate; }
    public void setFirstDueDate(LocalDate firstDueDate) { this.firstDueDate = firstDueDate; }
    public BigDecimal getRate() { return rate; }
    public void setRate(BigDecimal rate) { this.rate = rate; }
    public int getCycle() { return cycle; }
    public void setCycle(int cycle) { this.cycle = cycle; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public LocalDate getDisbursedOn() { return disbursedOn; }
    public void setDisbursedOn(LocalDate disbursedOn) { this.disbursedOn = disbursedOn; }
    public List<GroupLoanShare> getShares() { return shares; }
}
