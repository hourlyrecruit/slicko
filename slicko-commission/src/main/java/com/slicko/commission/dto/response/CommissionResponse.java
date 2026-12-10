package com.slicko.commission.dto.response;

import com.slicko.commission.domain.enums.CommissionStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** adjustments is filled on the detail view and empty in lists. */
public record CommissionResponse(UUID commissionId, UUID sellerOrderId, UUID orderId, UUID sellerId,
                                 long grossAmountPaise, long sellerOrderTotalPaise, int rateBps,
                                 long commissionAmountPaise, String currency, CommissionStatus status,
                                 Instant calculatedAt, Instant reversedAt, String ruleSnapshot,
                                 List<AdjustmentResponse> adjustments) {
}
