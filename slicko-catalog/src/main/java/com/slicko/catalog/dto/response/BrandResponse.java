
package com.slicko.catalog.dto.response;

import java.util.UUID;

/**
 * Response DTO for Brand API.
 *
 * Exposes brand information without revealing
 * internal database identifiers.
 */
public record BrandResponse(

    UUID brandId,

    String name,

    String slug,

    String description,

    String logoKey,

    boolean active

) {
}
