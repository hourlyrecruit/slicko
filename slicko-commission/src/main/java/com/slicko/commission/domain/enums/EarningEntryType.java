package com.slicko.commission.domain.enums;

/** Kind of ledger line in seller_earnings (append-only). */
public enum EarningEntryType {
    SALE,
    COMMISSION,
    REFUND_REVERSAL,
    CANCELLATION_REVERSAL,
    ADJUSTMENT,
    SETTLEMENT;

    /** True for the entries that carry a negative net after money went back to the customer. */
    public boolean isReversal() { return this == REFUND_REVERSAL || this == CANCELLATION_REVERSAL; }
}
