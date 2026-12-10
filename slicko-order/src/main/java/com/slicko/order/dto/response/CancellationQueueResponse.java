package com.slicko.order.dto.response;

import com.slicko.order.enums.CancellationScope;
import com.slicko.order.enums.CancellationStatus;

import java.time.Instant;
import java.util.UUID;

public record CancellationQueueResponse(
    UUID cancellationRequestId,
    UUID orderId,
    UUID sellerOrderId,
    UUID requestedByAuthUserId,
    String requesterRole,
    CancellationScope scope,
    String reasonCode,
    String reason,
    CancellationStatus status,
    Long refundAmountPaise,
    Instant createdAt,
    Instant decidedAt
) {}
