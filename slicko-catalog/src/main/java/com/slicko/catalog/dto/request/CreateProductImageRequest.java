package com.slicko.catalog.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record CreateProductImageRequest(

    @NotBlank(message = "Object key is required")
    @Size(max = 512, message = "Object key cannot exceed 512 characters")
    String objectKey,

    @Size(max = 250, message = "Alt text cannot exceed 250 characters")
    String altText,

    @Min(value = 0, message = "Sort order cannot be negative")
    Integer sortOrder,

    Boolean primaryImage,

    @NotBlank(message = "Content type is required")
    @jakarta.validation.constraints.Pattern(
        regexp = "image/(jpeg|png|webp)",
        message = "Unsupported content type"
    )
    String contentType,

    @NotNull(message = "Size is required")
    @Positive(message = "Size must be greater than zero")
    @jakarta.validation.constraints.Max(value = 5242880, message = "Image cannot exceed 5 MB")
    Long sizeBytes

) {
}
