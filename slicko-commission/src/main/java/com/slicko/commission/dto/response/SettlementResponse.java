package com.slicko.commission.dto.response;

import com.slicko.commission.domain.enums.SettlementStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record SettlementResponse(UUID settlementId, String settlementNumber, UUID sellerId,
                                 LocalDate periodStart, LocalDate periodEnd, SettlementStatus status,
                                 long grossAmountPaise, long commissionAmountPaise,
                                 long adjustmentAmountPaise, long netPayablePaise, String currency,
                                 long itemCount, Instant paidAt, String paymentReference) {
}
