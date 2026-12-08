package com.corebank.accounting;

import jakarta.persistence.*;

/** Profit-and-loss category. P&L entries are booked here instead of to an account. */
@Entity
public class PlCategory {
    public enum Type { INCOME, EXPENSE }

    @Id
    @Column(length = 20)
    private String code;
    private String description;
    @Enumerated(EnumType.STRING)
    private Type type;

    protected PlCategory() {}

    public PlCategory(String code, String description, Type type) {
        this.code = code;
        this.description = description;
        this.type = type;
    }

    public String getCode() { return code; }
    public String getDescription() { return description; }
    public Type getType() { return type; }
}
