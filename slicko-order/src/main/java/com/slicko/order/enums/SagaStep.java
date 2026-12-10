package com.slicko.order.enums;

public enum SagaStep {
    VALIDATED,
    ORDER_WRITTEN,
    INVENTORY_RESERVED,
    PAYMENT_CREATED,
    AWAITING_PAYMENT,
    CONFIRMED,
    COMPENSATING,
    COMPENSATED
}
