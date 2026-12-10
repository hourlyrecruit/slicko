package com.slicko.commission.domain.enums;

/** Which part of the seller order the commission rate is applied to (PD-08, so it stays configuration). */
public enum CalculationBase {
    /** Sum of line subtotals, before discount. */
    ITEM_SUBTOTAL,
    /** Subtotal minus discount. Default per the docs; excludes shipping and tax. */
    ITEM_SUBTOTAL_AFTER_DISCOUNT,
    /** Subtotal minus discount plus tax; still excludes shipping. */
    ITEM_TOTAL_WITH_TAX
}
