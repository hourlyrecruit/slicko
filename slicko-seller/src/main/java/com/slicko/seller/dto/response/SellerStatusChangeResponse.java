package com.slicko.seller.dto.response;

import com.slicko.seller.enums.SellerStatus;
import java.time.Instant;
import java.util.UUID;

/** Result of an admin decision on a seller. */
public record SellerStatusChangeResponse(UUID sellerId, SellerStatus status, Instant approvedAt,
                                         UUID approvedBy, Instant changedAt) {
}
