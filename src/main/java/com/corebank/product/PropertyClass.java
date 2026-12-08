package com.corebank.product;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Built-in building blocks. A property class defines which attributes a condition may hold and
 * which product lines can use it. Banks create any number of named properties from these classes
 * (for example two CHARGE properties: an arrangement fee and a payoff fee).
 */
public enum PropertyClass {

    TERM_AMOUNT("Amount and term", EnumSet.of(ProductLine.LENDING, ProductLine.DEPOSITS), attrs(
            "amount", AttrType.DECIMAL, "termMonths", AttrType.INTEGER,
            "minAmount", AttrType.DECIMAL, "maxAmount", AttrType.DECIMAL,
            "minTermMonths", AttrType.INTEGER, "maxTermMonths", AttrType.INTEGER)),

    INTEREST("Interest", EnumSet.allOf(ProductLine.class), attrs(
            "rate", AttrType.DECIMAL, "dayBasis", AttrType.CHOICE)),

    PAYMENT_SCHEDULE("Payment schedule", EnumSet.of(ProductLine.LENDING), attrs(
            "repaymentType", AttrType.CHOICE, "frequencyMonths", AttrType.INTEGER,
            "frequency", AttrType.CHOICE, "instalments", AttrType.INTEGER, "firstDueDate", AttrType.DATE,
            "autoCollect", AttrType.BOOLEAN)),

    CHARGE("Charge", EnumSet.allOf(ProductLine.class), attrs(
            "event", AttrType.CHOICE, "amount", AttrType.DECIMAL, "percentage", AttrType.DECIMAL,
            "minimum", AttrType.DECIMAL)),

    LIMIT("Overdraft limit", EnumSet.of(ProductLine.ACCOUNTS), attrs(
            "overdraftLimit", AttrType.DECIMAL)),

    INSURANCE("Loan insurance", EnumSet.of(ProductLine.LENDING), attrs(
            "insured", AttrType.BOOLEAN, "insuranceType", AttrType.CHOICE, "provider", AttrType.TEXT,
            "insuredCustomerId", AttrType.TEXT,
            "lifeCover", AttrType.BOOLEAN, "lifeCoverAmount", AttrType.DECIMAL,
            "disabilityCover", AttrType.BOOLEAN, "disabilityCoverAmount", AttrType.DECIMAL,
            "premiumAmount", AttrType.DECIMAL, "premiumRate", AttrType.DECIMAL, "reason", AttrType.TEXT));

    private static final Map<String, List<String>> CHOICES = Map.of(
            "dayBasis", List.of("ACT365", "ACT360"),
            "repaymentType", List.of("ANNUITY", "LINEAR", "BULLET"),
            "frequency", List.of("MONTHLY", "FORTNIGHTLY", "WEEKLY"),
            "event", List.of("NEW", "PAYOFF", "MATURITY"),
            "insuranceType", List.of("LIFE", "DISABILITY", "LIFE_AND_DISABILITY"));

    private final String description;
    private final Set<ProductLine> lines;
    private final Map<String, AttrType> attributes;

    PropertyClass(String description, Set<ProductLine> lines, Map<String, AttrType> attributes) {
        this.description = description;
        this.lines = lines;
        this.attributes = attributes;
    }

    public String getDescription() { return description; }
    public Set<ProductLine> getLines() { return lines; }
    public Map<String, AttrType> getAttributes() { return attributes; }

    public List<String> choices(String attr) { return CHOICES.getOrDefault(attr, List.of()); }

    public AttrType type(String attr) { return attributes.get(attr); }

    private static Map<String, AttrType> attrs(Object... kv) {
        Map<String, AttrType> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (AttrType) kv[i + 1]);
        return m;
    }
}
