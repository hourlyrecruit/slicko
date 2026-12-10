package com.slicko.catalog.client;

import java.util.List;
import java.util.UUID;

public record SellerEligibilityResponse(
        UUID sellerId,
        String status,
        boolean eligible,
        String fulfilmentType,
        List<String> reasons
) {
}
