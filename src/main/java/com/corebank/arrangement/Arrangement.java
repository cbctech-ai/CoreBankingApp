package com.corebank.arrangement;

import com.corebank.common.AuditedRecord;
import com.corebank.product.ProductLine;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A customer's contract created from a product: an account, a loan or a deposit. */
@Entity
public class Arrangement extends AuditedRecord {

    @Id
    @Column(length = 30)
    private String arrangementId;

    @Column(nullable = false, length = 40)
    private String productId;
    private int productVersionNo;
    private String groupId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ProductLine line;

    @Column(nullable = false)
    private String customerId;

    @Column(length = 3, nullable = false)
    private String currency;

    /** Ledger account that carries this arrangement's balance. Opened when NEW is authorised. */
    private String accountNumber;

    /** Customer's current/savings account used for disbursement, funding and repayments. */
    private String settlementAccount;

    @Column(precision = 19, scale = 2)
    private BigDecimal amount;
    @Column(precision = 19, scale = 2)
    private BigDecimal outstandingPrincipal = BigDecimal.ZERO;
    private Integer termMonths;

    private LocalDate startDate;
    private LocalDate maturityDate;

    @Enumerated(EnumType.STRING)
    private ArrangementState state = ArrangementState.PENDING;

    protected Arrangement() {}

    public Arrangement(String arrangementId, String productId, int productVersionNo, String groupId, ProductLine line,
                       String customerId, String currency) {
        this.arrangementId = arrangementId;
        this.productId = productId;
        this.productVersionNo = productVersionNo;
        this.groupId = groupId;
        this.line = line;
        this.customerId = customerId;
        this.currency = currency;
    }

    /** Deposits: interest accrued to date and not yet paid (booked to interest payable). */
    @Column(precision = 19, scale = 2)
    private BigDecimal interestAccrued = BigDecimal.ZERO;

    public BigDecimal getInterestAccrued() { return interestAccrued == null ? BigDecimal.ZERO : interestAccrued; }
    public void setInterestAccrued(BigDecimal v) { this.interestAccrued = v; }

    public String getArrangementId() { return arrangementId; }
    public String getProductId() { return productId; }
    public int getProductVersionNo() { return productVersionNo; }
    public String getGroupId() { return groupId; }
    public ProductLine getLine() { return line; }
    public String getCustomerId() { return customerId; }
    public String getCurrency() { return currency; }
    public String getAccountNumber() { return accountNumber; }
    public void setAccountNumber(String accountNumber) { this.accountNumber = accountNumber; }
    public String getSettlementAccount() { return settlementAccount; }
    public void setSettlementAccount(String settlementAccount) { this.settlementAccount = settlementAccount; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public BigDecimal getOutstandingPrincipal() { return outstandingPrincipal; }
    public void setOutstandingPrincipal(BigDecimal outstandingPrincipal) { this.outstandingPrincipal = outstandingPrincipal; }
    public Integer getTermMonths() { return termMonths; }
    public void setTermMonths(Integer termMonths) { this.termMonths = termMonths; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
    public LocalDate getMaturityDate() { return maturityDate; }
    public void setMaturityDate(LocalDate maturityDate) { this.maturityDate = maturityDate; }
    public ArrangementState getState() { return state; }
    public void setState(ArrangementState state) { this.state = state; }

    public boolean isRunning() { return state == ArrangementState.ACTIVE || state == ArrangementState.OVERDUE; }
}
