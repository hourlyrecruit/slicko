
package com.slicko.catalog.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record SaveProductAttributeValueRequest(

    @NotNull(message = "Attribute ID is required")
    UUID attributeId,

    @NotBlank(message = "Attribute value is required")
    @Size(max = 1000, message = "Attribute value cannot exceed 1000 characters")
    String value

) {
}
