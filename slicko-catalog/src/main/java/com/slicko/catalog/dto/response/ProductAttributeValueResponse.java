
package com.slicko.catalog.dto.response;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ProductAttributeValueResponse(

    UUID valueId,
    UUID productId,
    UUID attributeId,
    String attributeName,
    String attributeCode,
    String value,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt

) {
}
