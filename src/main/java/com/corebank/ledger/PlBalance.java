package com.corebank.ledger;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Version;

import java.math.BigDecimal;

/** Running balance of one P&L category in one currency. Credit balance positive (income), debit negative (expense). */
@Entity
public class PlBalance {
    @Id
    @Column(length = 30)
    private String id;
    private String plCategory;
    private String currency;
    @Column(precision = 19, scale = 2)
    private BigDecimal balance = BigDecimal.ZERO;
    @Column(precision = 19, scale = 2)
    private BigDecimal balanceLcy = BigDecimal.ZERO;
    @Version
    private long version;

    protected PlBalance() {}

    public PlBalance(String plCategory, String currency) {
        this.id = key(plCategory, currency);
        this.plCategory = plCategory;
        this.currency = currency;
    }

    public static String key(String plCategory, String currency) { return plCategory + "." + currency; }

    public String getId() { return id; }
    public String getPlCategory() { return plCategory; }
    public String getCurrency() { return currency; }
    public BigDecimal getBalance() { return balance; }
    public BigDecimal getBalanceLcy() { return balanceLcy; }
    public void add(BigDecimal signed, BigDecimal signedLcy) {
        balance = balance.add(signed);
        balanceLcy = balanceLcy.add(signedLcy);
    }
}
