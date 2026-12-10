
package com.slicko.catalog.dto.response;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ProductVariantResponse(

    UUID variantId,
    UUID productId,
    String sku,
    String variantName,
    Long pricePaise,
    Long mrpPaise,
    String currency,
    String status,
    boolean defaultVariant,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt

) {
}
