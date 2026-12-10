package com.slicko.commission.dto.event;

import java.util.UUID;

/** Payload of ORDER_CANCELLED. A null sellerOrderId means the whole order was cancelled. */
public record OrderCancelledPayload(
    UUID orderId,
    UUID sellerOrderId,
    String reasonCode,
    Long cancelledAmountPaise) {
}
