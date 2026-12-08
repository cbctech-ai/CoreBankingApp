package com.corebank.arrangement;

import com.corebank.product.Conditions;
import com.corebank.product.PropertyClass;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The conditions of an arrangement in force on one date, keyed by property id. */
public class ConditionSet {

    private final Map<String, Conditions> byProperty = new LinkedHashMap<>();

    public void put(Conditions c) { byProperty.put(c.propertyId(), c); }

    public Conditions get(String propertyId) { return byProperty.get(propertyId); }

    /** First property of a class (most products have one INTEREST, one TERM_AMOUNT, ...). */
    public Conditions first(PropertyClass pc) {
        return byProperty.values().stream().filter(c -> c.propertyClass() == pc).findFirst().orElse(null);
    }

    public List<Conditions> all(PropertyClass pc) {
        return byProperty.values().stream().filter(c -> c.propertyClass() == pc).toList();
    }

    public Collection<Conditions> all() { return byProperty.values(); }
}
