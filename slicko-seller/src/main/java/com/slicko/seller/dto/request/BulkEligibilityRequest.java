package com.slicko.seller.dto.request;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** Body of POST /internal/v1/sellers/eligibility/bulk (F-SELLER-11). */
public record BulkEligibilityRequest(
        @NotEmpty @Size(max = 200) List<UUID> sellerIds) {
}
