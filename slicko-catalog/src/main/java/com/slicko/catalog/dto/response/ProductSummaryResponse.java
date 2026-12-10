package com.slicko.catalog.dto.response;

import java.util.UUID;

public record ProductSummaryResponse(
        UUID productId,
        String name,
        String slug,
        UUID categoryId,
        String brandName,
        UUID sellerId,
        String sellerName,
        Long minPricePaise,
        Long maxPricePaise,
        String currency,
        String primaryImageKey,
        String availabilityHint
) {
}
