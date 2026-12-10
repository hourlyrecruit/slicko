
package com.slicko.catalog.dto.response;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ProductImageResponse(

    UUID imageId,
    UUID productId,
    String objectKey,
    String altText,
    Integer sortOrder,
    boolean primaryImage,
    OffsetDateTime createdAt

) {
}
