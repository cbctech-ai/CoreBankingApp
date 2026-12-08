package com.corebank.arrangement;

public enum ArrangementState {
    /** NEW activity not yet authorised. */
    PENDING,
    /** Running normally. */
    ACTIVE,
    /** Lending: at least one instalment unpaid after its due date. */
    OVERDUE,
    /** Deposits: paid out at maturity. */
    MATURED,
    /** Lending/deposits: paid off before maturity. */
    SETTLED,
    /** Accounts: closed by the customer. */
    CLOSED,
    /** NEW activity rejected. */
    REJECTED
}
