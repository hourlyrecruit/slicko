package com.slicko.commission.dto.response;

import com.slicko.commission.domain.enums.EarningEntryType;
import com.slicko.commission.domain.enums.EarningStatus;
import java.time.Instant;
import java.util.UUID;

public record LedgerEntryResponse(UUID entryId, UUID sellerOrderId, UUID orderId, EarningEntryType entryType,
                                  long grossAmountPaise, long commissionAmountPaise,
                                  long adjustmentAmountPaise, long netAmountPaise, EarningStatus status,
                                  Instant eligibleAt, Instant createdAt) {
}
