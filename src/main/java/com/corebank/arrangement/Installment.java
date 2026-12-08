package com.corebank.arrangement;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(indexes = @Index(columnList = "arrangementId"))
public class Installment {

    public enum Status { DUE, PAID, OVERDUE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 30)
    private String arrangementId;

    private int number;
    private LocalDate dueDate;

    @Column(precision = 19, scale = 2) private BigDecimal principalDue;
    @Column(precision = 19, scale = 2) private BigDecimal interestDue;
    @Column(precision = 19, scale = 2) private BigDecimal principalPaid = BigDecimal.ZERO;
    @Column(precision = 19, scale = 2) private BigDecimal interestPaid = BigDecimal.ZERO;
    /** Principal outstanding after this instalment is paid. */
    @Column(precision = 19, scale = 2) private BigDecimal closingPrincipal;

    /** Interest of this instalment accrued so far (booked to interest receivable). */
    @Column(precision = 19, scale = 2) private BigDecimal interestAccrued = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    private Status status = Status.DUE;

    private LocalDate paidDate;

    protected Installment() {}

    public Installment(String arrangementId, int number, LocalDate dueDate, BigDecimal principalDue, BigDecimal interestDue,
                       BigDecimal closingPrincipal) {
        this.arrangementId = arrangementId;
        this.number = number;
        this.dueDate = dueDate;
        this.principalDue = principalDue;
        this.interestDue = interestDue;
        this.closingPrincipal = closingPrincipal;
    }

    public BigDecimal totalDue() { return principalDue.add(interestDue); }
    public BigDecimal principalOutstanding() { return principalDue.subtract(principalPaid); }
    public BigDecimal interestOutstanding() { return interestDue.subtract(interestPaid); }
    public BigDecimal outstanding() { return principalOutstanding().add(interestOutstanding()); }

    public Long getId() { return id; }
    public String getArrangementId() { return arrangementId; }
    public int getNumber() { return number; }
    public LocalDate getDueDate() { return dueDate; }
    public BigDecimal getPrincipalDue() { return principalDue; }
    public BigDecimal getInterestDue() { return interestDue; }
    public BigDecimal getPrincipalPaid() { return principalPaid; }
    public void setPrincipalPaid(BigDecimal principalPaid) { this.principalPaid = principalPaid; }
    public BigDecimal getInterestPaid() { return interestPaid; }
    public void setInterestPaid(BigDecimal interestPaid) { this.interestPaid = interestPaid; }
    public BigDecimal getInterestAccrued() { return interestAccrued == null ? BigDecimal.ZERO : interestAccrued; }
    public void setInterestAccrued(BigDecimal v) { this.interestAccrued = v; }
    /** Accrued interest not yet received. */
    public BigDecimal accruedUnpaid() { return getInterestAccrued().subtract(interestPaid).max(BigDecimal.ZERO); }
    public BigDecimal getClosingPrincipal() { return closingPrincipal; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public LocalDate getPaidDate() { return paidDate; }
    public void setPaidDate(LocalDate paidDate) { this.paidDate = paidDate; }
}
