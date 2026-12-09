package com.slicko.seller.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of POST /api/v1/admin/sellers/{sellerId}/suspend (F-SELLER-08). */
public record SuspendRequest(
        @Size(max = 40) String reasonCode,
        @NotBlank @Size(max = 500) String reason,
        Boolean blockFulfilment) {
}
