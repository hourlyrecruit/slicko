package com.slicko.cart.client;

import com.slicko.cart.enums.AvailabilityStatus;

import java.util.UUID;

public record InventoryAvailabilityResponse(

    String sku,

    UUID sellerId,

    Integer availableQuantity,

    AvailabilityStatus status

) {
}
