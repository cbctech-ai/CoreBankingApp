package com.corebank.common;

/**
 * Life-cycle of every record that goes through maker-checker.
 * UNAUTHORISED: entered by an inputter, waiting for a second person.
 * LIVE: authorised and in effect.
 * REVERSED: cancelled after authorisation (transactions) or rejected before it.
 * CLOSED: no longer active (accounts, loans).
 */
public enum RecordStatus {
    UNAUTHORISED, LIVE, REVERSED, CLOSED
}
