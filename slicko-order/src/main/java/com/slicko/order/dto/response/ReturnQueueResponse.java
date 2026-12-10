package com.slicko.order.dto.response;

import com.slicko.order.enums.ReturnStatus;

import java.time.Instant;
import java.util.UUID;

public record ReturnQueueResponse(
    UUID returnRequestId,
    UUID orderId,
    UUID sellerOrderId,
    UUID orderItemId,
    UUID requestedByAuthUserId,
    Integer quantity,
    String reasonCode,
    String reason,
    ReturnStatus status,
    Long refundAmountPaise,
    Instant createdAt,
    Instant decidedAt
) {}
