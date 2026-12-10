
package com.slicko.catalog.dto.response;

import com.slicko.catalog.enums.AttributeType;

import java.util.UUID;

public record ProductAttributeResponse(

    UUID attributeId,
    UUID categoryId,
    String name,
    String code,
    AttributeType dataType,
    boolean filterable

) {
}
