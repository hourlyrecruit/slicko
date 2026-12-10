package com.slicko.inventory.enums;

public enum MovementType {

    /**
     * Stock added when inventory is created or replenished.
     */
    STOCK_IN,

    /**
     * Stock removed due to an order being fulfilled.
     */
    STOCK_OUT,

    /**
     * Stock temporarily reserved for an order.
     */
    RESERVED,

    /**
     * Previously reserved stock is released and becomes available.
     */
    RELEASED,

    /**
     * Stock quantity increased through a manual adjustment.
     */
    ADJUSTMENT_IN,

    /**
     * Stock quantity decreased through a manual adjustment.
     */
    ADJUSTMENT_OUT,

    /**
     * Stock returned by a customer.
     */
    RETURN_IN,

    /**
     * Stock written off due to damage, loss, or expiry.
     */
    WRITE_OFF
}
