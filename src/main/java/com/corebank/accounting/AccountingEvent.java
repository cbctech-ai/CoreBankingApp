package com.corebank.accounting;

import com.corebank.product.MapConverter;
import jakarta.persistence.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/** A business event that was turned into entries. Reversing it reverses all its entries together. */
@Entity
@Table(indexes = @Index(columnList = "sourceRef"))
public class AccountingEvent {
    /**
     * POSTED: entries booked. REVERSED: booked, then reversed by another event. PENDING_VALUE_DATE: forward-valued,
     * nothing booked yet; close of business books it when its value date arrives. CANCELLED: a pending event withdrawn.
     */
    public enum Status { POSTED, REVERSED, PENDING_VALUE_DATE, CANCELLED }

    @Id
    @Column(length = 30)
    private String reference;
    @Column(nullable = false, length = 40)
    private String eventType;
    /** Module record that raised it, e.g. a teller transaction or arrangement activity reference. */
    @Column(length = 40)
    private String sourceRef;
    @Column(length = 3)
    private String currency;
    private LocalDate bookingDate;
    private LocalDate valueDate;
    private LocalDateTime systemTime;
    private String narrative;
    @Enumerated(EnumType.STRING)
    private Status status = Status.POSTED;
    private String reversalOf;
    private String reversedBy;

    @Convert(converter = MapConverter.class)
    @Column(length = 1000)
    private Map<String, String> roles = new LinkedHashMap<>();

    @Convert(converter = MapConverter.class)
    @Column(length = 1000)
    private Map<String, String> amounts = new LinkedHashMap<>();

    @Convert(converter = MapConverter.class)
    @Column(length = 500)
    private Map<String, String> amountCurrencies = new LinkedHashMap<>();

    /** Funds-check override given when the event was raised (kept for forward-valued events). */
    private Boolean checkFunds;

    /** Why a forward-valued event could not be booked yet (for example insufficient funds). */
    private String lastError;

    protected AccountingEvent() {}

    public AccountingEvent(String reference, String eventType, String sourceRef, String currency, LocalDate bookingDate,
                           LocalDate valueDate, String narrative, Map<String, String> roles, Map<String, String> amounts) {
        this.reference = reference;
        this.eventType = eventType;
        this.sourceRef = sourceRef;
        this.currency = currency;
        this.bookingDate = bookingDate;
        this.valueDate = valueDate;
        this.systemTime = LocalDateTime.now();
        this.narrative = narrative;
        this.roles = new LinkedHashMap<>(roles);
        this.amounts = new LinkedHashMap<>(amounts);
    }

    public String getReference() { return reference; }
    public String getEventType() { return eventType; }
    public String getSourceRef() { return sourceRef; }
    public String getCurrency() { return currency; }
    public LocalDate getBookingDate() { return bookingDate; }
    public LocalDate getValueDate() { return valueDate; }
    public LocalDateTime getSystemTime() { return systemTime; }
    public String getNarrative() { return narrative; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public String getReversalOf() { return reversalOf; }
    public void setReversalOf(String reversalOf) { this.reversalOf = reversalOf; }
    public String getReversedBy() { return reversedBy; }
    public void setReversedBy(String reversedBy) { this.reversedBy = reversedBy; }
    public Map<String, String> getRoles() { return roles; }
    public Map<String, String> getAmounts() { return amounts; }
    public Map<String, String> getAmountCurrencies() { return amountCurrencies == null ? Map.of() : amountCurrencies; }
    public void setAmountCurrencies(Map<String, String> m) { this.amountCurrencies = new LinkedHashMap<>(m); }
    public Boolean getCheckFunds() { return checkFunds; }
    public void setCheckFunds(Boolean checkFunds) { this.checkFunds = checkFunds; }
    public String getLastError() { return lastError; }
    public void setLastError(String lastError) { this.lastError = lastError; }
    public void setBookingDate(LocalDate bookingDate) { this.bookingDate = bookingDate; }
}
