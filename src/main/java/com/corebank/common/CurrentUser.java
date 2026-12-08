package com.corebank.common;

/**
 * Phase 1 identifies the user with the X-User request header (default INPUTTER).
 * Replace with Spring Security / SSO in a later phase.
 */
public final class CurrentUser {
    public static final String HEADER = "X-User";
    public static final String DEFAULT = "INPUTTER";

    private CurrentUser() {}

    public static String of(String header) {
        return (header == null || header.isBlank()) ? DEFAULT : header.trim().toUpperCase();
    }
}
