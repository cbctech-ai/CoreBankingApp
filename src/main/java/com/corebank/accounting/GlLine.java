package com.corebank.accounting;

import jakarta.persistence.*;

/** A line of the general ledger (chart of accounts). Balances roll up here for the balance sheet and P&L. */
@Entity
public class GlLine {
    public enum Type { ASSET, LIABILITY, EQUITY, INCOME, EXPENSE }

    @Id
    @Column(length = 20)
    private String id;
    private String description;
    @Enumerated(EnumType.STRING)
    private Type type;
    private int sortOrder;

    protected GlLine() {}

    public GlLine(String id, String description, Type type, int sortOrder) {
        this.id = id;
        this.description = description;
        this.type = type;
        this.sortOrder = sortOrder;
    }

    public String getId() { return id; }
    public String getDescription() { return description; }
    public Type getType() { return type; }
    public int getSortOrder() { return sortOrder; }
}
