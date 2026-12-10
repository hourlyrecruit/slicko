package com.slicko.seller.dto.response;

import com.slicko.seller.enums.SellerStatus;
import java.time.Instant;
import java.util.UUID;

/** One row of the seller status audit trail. */
public record StatusHistoryResponse(SellerStatus fromStatus, SellerStatus toStatus, String reasonCode,
                                    String reason, UUID actorAuthUserId, String actorRole,
                                    String correlationId, Instant occurredAt) {
}
