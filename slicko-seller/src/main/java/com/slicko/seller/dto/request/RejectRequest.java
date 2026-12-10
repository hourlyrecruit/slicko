package com.slicko.seller.dto.request;

import com.slicko.seller.enums.RejectionReasonCode;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Body of POST /api/v1/admin/sellers/{sellerId}/reject (F-SELLER-07). */
public record RejectRequest(
        @NotNull RejectionReasonCode reasonCode,
        @Size(max = 500) String reason) {
}
