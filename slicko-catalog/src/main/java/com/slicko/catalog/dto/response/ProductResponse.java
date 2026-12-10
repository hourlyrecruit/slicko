
package com.slicko.catalog.dto.response;

import com.slicko.catalog.enums.ProductStatus;

import java.util.UUID;

/**
 * Response DTO for Product API.
 *
 * Exposes product information without revealing
 * internal database identifiers.
 */
public record ProductResponse(

    UUID productId,

    UUID sellerId,

    String name,

    String slug,

    String description,

    ProductStatus status,

    UUID categoryId,

    UUID brandId,

    Long minPricePaise,

    Long maxPricePaise

) {
}
