
package com.slicko.inventory.dto.response;

public record AvailabilityResponse(

    Long productId,
    Long sellerId,
    String sku,
    Integer requestedQuantity,
    Integer availableQuantity,
    Boolean available

) {
}
