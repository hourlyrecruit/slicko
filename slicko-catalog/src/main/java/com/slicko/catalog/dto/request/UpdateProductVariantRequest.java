
package com.slicko.catalog.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record UpdateProductVariantRequest(

    @NotBlank(message = "Variant name is required")
    @Size(max = 120)
    String variantName,

    @NotNull
    @Positive(message = "Selling price must be greater than zero")
    Long pricePaise,

    @NotNull
    @Positive(message = "MRP must be greater than zero")
    Long mrpPaise,

    @Min(value = 0, message = "Tax rate cannot be negative")
    @Max(value = 5000, message = "Tax rate cannot exceed 5000 basis points")
    Integer taxRateBps,

    @Min(value = 0, message = "Weight cannot be negative")
    Integer weightGrams,

    @Positive(message = "Length must be greater than zero")
    Integer lengthMm,

    @Positive(message = "Width must be greater than zero")
    Integer widthMm,

    @Positive(message = "Height must be greater than zero")
    Integer heightMm

) {
}
