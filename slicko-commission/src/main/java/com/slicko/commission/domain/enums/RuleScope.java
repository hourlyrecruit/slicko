package com.slicko.commission.domain.enums;

/** Who a commission rule applies to. Precedence: SELLER beats CATEGORY beats GLOBAL (F-COM-01). */
public enum RuleScope {
    GLOBAL(1),
    CATEGORY(2),
    SELLER(3);

    private final int precedence;

    RuleScope(int precedence) { this.precedence = precedence; }

    /** Higher wins when several rules match the same seller order. */
    public int precedence() { return precedence; }
}
