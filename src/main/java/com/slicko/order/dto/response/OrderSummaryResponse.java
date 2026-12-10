package com.slicko.order.dto.response;

import com.slicko.order.enums.OrderStatus;
import java.time.Instant;
import java.util.UUID;

public record OrderSummaryResponse(
    UUID orderId,
    String orderNumber,
    OrderStatus status,
    Long grandTotalPaise,
    String currency,
    Instant placedAt
) {
}
