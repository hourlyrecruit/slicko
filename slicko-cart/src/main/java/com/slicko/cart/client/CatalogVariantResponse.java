package com.slicko.cart.client;

import java.util.UUID;

/**
 * Mapping for Catalog's internal variant lookup
 * ({@code GET /internal/v1/products/variants}), whose payload is
 * {@code VariantLookupResponse}. Field order and names mirror that DTO:
 * {@code status} is the variant status ("ACTIVE" for a purchasable
 * variant). Catalog sends no seller-eligibility flag here; checkout
 * re-checks seller eligibility through its own validation call.
 */
public record CatalogVariantResponse(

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
