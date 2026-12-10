package com.slicko.cart.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AddItemRequest(

    @NotBlank(message = "SKU is required")
    @Size(min = 3, max = 64, message = "SKU must be between 3 and 64 characters")
    @Pattern(
        regexp = "^[A-Z0-9][A-Z0-9-]{2,63}$",
        message = "SKU format is invalid"
    )
    String sku,

    @NotNull(message = "Quantity is required")
    @Min(value = 1, message = "Minimum quantity is 1")
    @Max(value = 10, message = "Maximum quantity is 10")
    Integer quantity

) {
}
