package com.slicko.commission.dto.response;

import com.slicko.commission.domain.enums.AdjustmentStatus;
import com.slicko.commission.domain.enums.AdjustmentType;
import java.time.Instant;
import java.util.UUID;

public record AdjustmentResponse(UUID adjustmentId, UUID sellerId, UUID sellerOrderId, UUID refundId,
                                 AdjustmentType adjustmentType, long amountPaise, String currency,
                                 String reason, AdjustmentStatus status, Instant createdAt) {
}
