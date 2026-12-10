package com.slicko.commission.dto.event;

import java.time.Instant;
import java.util.UUID;

/** Payload of REFUND_COMPLETED (kafka-events.md 5.5). */
public record RefundCompletedPayload(
    UUID refundId,
    UUID paymentId,
    UUID orderId,
    UUID sellerOrderId,
    long amountPaise,
    String currency,
    Instant processedAt) {
}
