
package com.slicko.inventory.dto.response;

import java.util.UUID;

public record AvailabilityResponse(

    UUID productId,
    UUID sellerId,
    String sku,
    Integer requestedQuantity,
    Integer availableQuantity,
    Boolean available

) {
}
