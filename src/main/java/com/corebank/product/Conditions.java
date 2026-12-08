package com.corebank.product;

import java.math.BigDecimal;
import java.util.Map;

/** Typed read access to a condition's attribute map. */
public record Conditions(String propertyId, PropertyClass propertyClass, Map<String, String> values) {

    public String text(String attr) { return values.get(attr); }

    public BigDecimal decimal(String attr) {
        String v = values.get(attr);
        return v == null ? null : new BigDecimal(v);
    }

    public BigDecimal decimalOrZero(String attr) {
        BigDecimal d = decimal(attr);
        return d == null ? BigDecimal.ZERO : d;
    }

    public Integer integer(String attr) {
        String v = values.get(attr);
        return v == null ? null : Integer.valueOf(v);
    }

    public java.time.LocalDate date(String attr) {
        String v = values.get(attr);
        return v == null ? null : java.time.LocalDate.parse(v);
    }

    public boolean bool(String attr) { return "true".equals(values.get(attr)); }
}
