package com.slicko.cart.dto.response;

import com.slicko.cart.enums.AvailabilityStatus;
import com.slicko.cart.enums.ValidationStatus;

import java.time.Instant;
import java.util.UUID;

public record CartItemResponse(

    String sku,

    UUID productId,

    String productName,

    String variantName,

    UUID sellerId,

    String sellerName,

    String imageKey,

    Integer quantity,

    Long unitPricePaise,

    Long mrpPaise,

    Long lineTotalPaise,

    AvailabilityStatus availabilityStatus,

    ValidationStatus validationStatus,

    Instant priceCapturedAt

) {
}
