package com.slicko.cart.client;

import java.util.UUID;

/**
 * One inventory availability result, as sent by
 * {@code GET /internal/v1/inventory/availability}.
 * The cart maps {@code available} and {@code availableQuantity} to its own
 * availability status; the inventory service sends no status field.
 */
public record InventoryAvailabilityResponse(

    UUID productId,

    UUID sellerId,

    String sku,

    Integer requestedQuantity,

    Integer availableQuantity,

    Boolean available

) {
}
