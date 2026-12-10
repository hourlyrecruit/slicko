
package com.slicko.catalog.dto.request;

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
    Long mrpPaise

) {
}
