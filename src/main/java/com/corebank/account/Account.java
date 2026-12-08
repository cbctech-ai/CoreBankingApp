package com.corebank.account;

import com.corebank.common.AuditedRecord;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Balance sign convention: a positive balance is a credit balance (the bank owes the holder),
 * a negative balance is a debit balance (the holder owes the bank). Credits add, debits subtract.
 */
@Entity
public class Account extends AuditedRecord {

    @Id
    @Column(length = 30)
    private String accountNumber;

    /** Null for internal accounts. */
    private String customerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AccountCategory category;

    @Column(nullable = false, length = 3)
    private String currency;

    private String title;

    /** For internal accounts: CASH, INSURANCE_PAYABLE, SUSPENSE, INTEREST_RECEIVABLE, INTEREST_PAYABLE, POSITION. */
    private String internalCode;

    /** Product group of the arrangement that owns this account (used for GL mapping). */
    private String productGroup;

    @Column(precision = 19, scale = 2, nullable = false)
    private BigDecimal balance = BigDecimal.ZERO;

    @Column(precision = 19, scale = 2, nullable = false)
    private BigDecimal overdraftLimit = BigDecimal.ZERO;

    /** Annual credit interest rate in percent (savings). */
    @Column(precision = 9, scale = 4, nullable = false)
    private BigDecimal interestRate = BigDecimal.ZERO;

    /** Interest accrued but not yet capitalised. */
    @Column(precision = 19, scale = 6, nullable = false)
    private BigDecimal accruedInterest = BigDecimal.ZERO;

    private LocalDate openingDate;
    private LocalDate closingDate;

    private boolean postingRestricted;

    protected Account() {}

    public Account(String accountNumber, AccountCategory category, String currency) {
        this.accountNumber = accountNumber;
        this.category = category;
        this.currency = currency;
    }

    /** Interest accrued to the general ledger (interest payable) and not yet capitalised, in whole cents. */
    @Column(precision = 19, scale = 2)
    private BigDecimal interestAccrualBooked = BigDecimal.ZERO;

    public boolean isCustomerAccount() { return category != AccountCategory.INTERNAL; }

    /** Current and savings accounts are funds-checked on debits that ask for it. */
    public boolean isFundsChecked() { return category == AccountCategory.CURRENT || category == AccountCategory.SAVINGS; }

    /** Funds available for debit, including any overdraft limit. Internal accounts are unrestricted. */
    public BigDecimal available() {
        return balance.add(overdraftLimit);
    }

    public String getAccountNumber() { return accountNumber; }
    public String getCustomerId() { return customerId; }
    public void setCustomerId(String customerId) { this.customerId = customerId; }
    public AccountCategory getCategory() { return category; }
    public String getCurrency() { return currency; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getInternalCode() { return internalCode; }
    public String getProductGroup() { return productGroup; }
    public void setProductGroup(String productGroup) { this.productGroup = productGroup; }
    public void setInternalCode(String internalCode) { this.internalCode = internalCode; }
    public BigDecimal getBalance() { return balance; }
    public void setBalance(BigDecimal balance) { this.balance = balance; }
    public BigDecimal getOverdraftLimit() { return overdraftLimit; }
    public void setOverdraftLimit(BigDecimal overdraftLimit) { this.overdraftLimit = overdraftLimit; }
    public BigDecimal getInterestRate() { return interestRate; }
    public void setInterestRate(BigDecimal interestRate) { this.interestRate = interestRate; }
    public BigDecimal getAccruedInterest() { return accruedInterest; }
    public void setAccruedInterest(BigDecimal accruedInterest) { this.accruedInterest = accruedInterest; }
    public BigDecimal getInterestAccrualBooked() { return interestAccrualBooked == null ? BigDecimal.ZERO : interestAccrualBooked; }
    public void setInterestAccrualBooked(BigDecimal v) { this.interestAccrualBooked = v; }
    public LocalDate getOpeningDate() { return openingDate; }
    public void setOpeningDate(LocalDate openingDate) { this.openingDate = openingDate; }
    public LocalDate getClosingDate() { return closingDate; }
    public void setClosingDate(LocalDate closingDate) { this.closingDate = closingDate; }
    public boolean isPostingRestricted() { return postingRestricted; }
    public void setPostingRestricted(boolean postingRestricted) { this.postingRestricted = postingRestricted; }
}
