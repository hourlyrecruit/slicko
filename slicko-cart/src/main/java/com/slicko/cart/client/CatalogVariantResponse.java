package com.slicko.cart.client;

import java.util.UUID;

/**
 * Provisional response mapping for Catalog bulk variant lookup.
 *
 * Confirm productStatus and sellerEligible field names
 * with the Catalog team before live integration.
 */
public record CatalogVariantResponse(

    String sku,

    UUID productId,

    UUID variantId,

    String productName,

    String variantName,

    UUID sellerId,

    Long unitPricePaise,

    Long mrpPaise,

    String currency,

    String imageKey,

    String productStatus,

    Boolean sellerEligible

) {
}
