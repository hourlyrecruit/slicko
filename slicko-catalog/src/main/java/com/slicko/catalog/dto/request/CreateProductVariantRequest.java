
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

    Boolean defaultVariant

) {
}
