
package com.slicko.catalog.dto.request;

import jakarta.validation.constraints.*;

public record CreateProductVariantRequest(

    @NotBlank(message = "SKU is required")
    @Size(max = 64, message = "SKU cannot exceed 64 characters")
    @Pattern(
        regexp = "^[A-Z0-9][A-Z0-9-]{2,63}$",
        message = "SKU must contain 3-64 uppercase letters, numbers or hyphens"
    )
    String sku,

    @NotBlank(message = "Variant name is required")
    @Size(max = 120)
    String variantName,

    @NotNull
    @Positive(message = "Selling price must be greater than zero")
    Long pricePaise,

    @NotNull
    @Positive(message = "MRP must be greater than zero")
    Long mrpPaise,

    @NotBlank
    @Pattern(regexp = "INR", message = "Only INR currency is supported")
    String currency,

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
    Integer heightMm,

    Boolean defaultVariant

) {
}
