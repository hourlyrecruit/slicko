
package com.slicko.catalog.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Min;

public record CreateProductImageRequest(

    @NotBlank(message = "Object key is required")
    @Size(max = 512, message = "Object key cannot exceed 512 characters")
    String objectKey,

    @Size(max = 250, message = "Alt text cannot exceed 250 characters")
    String altText,

    @Min(value = 0, message = "Sort order cannot be negative")
    Integer sortOrder,

    Boolean primaryImage

) {
}
