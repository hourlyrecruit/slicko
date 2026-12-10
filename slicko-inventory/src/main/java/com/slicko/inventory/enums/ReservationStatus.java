package com.slicko.inventory.enums;

public enum ReservationStatus {

    /**
     * Stock has been reserved temporarily for an order.
     */
    RESERVED,

    /**
     * Reserved stock has been confirmed after successful payment/order confirmation.
     */
    COMMITTED,

    /**
     * Reserved stock has been released due to cancellation or payment failure.
     */
    RELEASED,

    /**
     * Reservation expired before it was confirmed.
     */
    EXPIRED
}
