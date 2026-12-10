package com.slicko.catalog.dto.response;

import java.util.List;
import java.util.UUID;

public record CheckoutValidationResponse(
        boolean valid,
        List<CheckoutLineResult> lines,
        List<CheckoutLineResult> rejections
) {
    public record CheckoutLineResult(
            String sku,
            boolean valid,
            UUID productId,
            UUID variantId,
            String productName,
            String variantName,
            UUID sellerId,
            String sellerName,
            Long unitPricePaise,
            Long mrpPaise,
            String currency,
            Integer taxRateBps,
            String taxCode,
            String imageKey,
            String fulfilmentType,
            String reasonCode
    ) {
    }
}
