package com.corebank.arrangement;

import com.corebank.product.ProductLine;

import java.util.EnumSet;
import java.util.Set;

/** What can happen to an arrangement over its life. */
public enum ActivityType {
    NEW(EnumSet.allOf(ProductLine.class), true),
    CHANGE_CONDITION(EnumSet.allOf(ProductLine.class), true),
    REPAY(EnumSet.of(ProductLine.LENDING), true),
    PAYOFF(EnumSet.of(ProductLine.LENDING, ProductLine.DEPOSITS), true),
    CLOSE(EnumSet.of(ProductLine.ACCOUNTS), true),
    /** System: instalment collection at close of business. */
    COLLECT(EnumSet.of(ProductLine.LENDING), false),
    /** System: deposit paid out at maturity. */
    MATURE(EnumSet.of(ProductLine.DEPOSITS), false);

    private final Set<ProductLine> lines;
    private final boolean userActivity;

    ActivityType(Set<ProductLine> lines, boolean userActivity) {
        this.lines = lines;
        this.userActivity = userActivity;
    }

    public boolean allowedFor(ProductLine line) { return lines.contains(line); }
    public boolean isUserActivity() { return userActivity; }
}
