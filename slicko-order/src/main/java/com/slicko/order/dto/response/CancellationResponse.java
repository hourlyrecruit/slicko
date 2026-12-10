package com.slicko.order.dto.response;

import com.slicko.order.enums.CancellationStatus;

import java.util.UUID;

public record CancellationResponse(

    UUID cancellationRequestId,
    CancellationStatus status,
    UUID cancelledSellerOrderId,
    Long refundAmountPaise,
    String refundStatus

) {
}
