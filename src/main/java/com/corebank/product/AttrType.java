package com.corebank.product;

import com.corebank.common.BusinessException;

import java.math.BigDecimal;
import java.util.List;

public enum AttrType {
    DECIMAL, INTEGER, BOOLEAN, TEXT, CHOICE, DATE;

    /** Checks and normalises a raw value. Returns null for blank input. */
    public String normalise(String attr, String raw, List<String> choices) {
        if (raw == null || raw.isBlank()) return null;
        String v = raw.trim();
        try {
            return switch (this) {
                case DECIMAL -> new BigDecimal(v).stripTrailingZeros().toPlainString();
                case INTEGER -> String.valueOf(Integer.parseInt(v));
                case BOOLEAN -> {
                    String u = v.toUpperCase();
                    if (u.equals("Y") || u.equals("YES") || u.equals("TRUE")) yield "true";
                    if (u.equals("N") || u.equals("NO") || u.equals("FALSE")) yield "false";
                    throw new IllegalArgumentException();
                }
                case TEXT -> v;
                case DATE -> {
                    try { yield java.time.LocalDate.parse(v).toString(); }
                    catch (java.time.format.DateTimeParseException e) { throw new IllegalArgumentException(); }
                }
                case CHOICE -> {
                    String u = v.toUpperCase();
                    if (!choices.contains(u)) throw new IllegalArgumentException();
                    yield u;
                }
            };
        } catch (IllegalArgumentException e) {
            throw BusinessException.badRequest("Attribute " + attr + ": '" + raw + "' is not a valid " + this
                    + (this == CHOICE ? " " + choices : ""));
        }
    }

    public boolean isNumeric() { return this == DECIMAL || this == INTEGER; }
}
