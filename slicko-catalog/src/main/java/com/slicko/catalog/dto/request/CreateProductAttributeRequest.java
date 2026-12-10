
package com.slicko.catalog.dto.request;

import com.slicko.catalog.enums.AttributeType;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateProductAttributeRequest(

    @NotBlank(message = "Attribute name is required")
    @Size(max = 80, message = "Name cannot exceed 80 characters")
    String name,

    @NotBlank(message = "Attribute code is required")
    @Size(max = 80, message = "Code cannot exceed 80 characters")
    String code,

    @NotNull(message = "Attribute data type is required")
    AttributeType dataType,

    UUID categoryId,

    Boolean filterable

) {
}
