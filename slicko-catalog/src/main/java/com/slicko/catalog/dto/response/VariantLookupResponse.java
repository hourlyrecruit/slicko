package com.slicko.catalog.dto.response;

import java.util.UUID;

public record VariantLookupResponse(
        UUID productId,
        UUID variantId,
        String productName,
        String variantName,
        String sku,
        UUID sellerId,
        Long unitPricePaise,
        Long mrpPaise,
        String currency,
        Integer taxRateBps,
        String taxCode,
        String imageKey,
        String status
) {
}
