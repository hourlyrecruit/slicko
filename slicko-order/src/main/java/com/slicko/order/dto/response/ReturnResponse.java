package com.slicko.order.dto.response;

import com.slicko.order.enums.ReturnStatus;

import java.time.Instant;
import java.util.UUID;

public record ReturnResponse(

    UUID returnRequestId,
    UUID orderId,
    UUID sellerOrderId,
    UUID orderItemId,
    Integer quantity,
    ReturnStatus status,
    Long refundAmountPaise,
    Instant createdAt

) {
}
