package com.slicko.cart.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record WishlistItemRequest(

    @NotBlank(message = "SKU is required")
    @Size(min = 3, max = 64)
    @Pattern(
        regexp = "^[A-Z0-9][A-Z0-9-]{2,63}$",
        message = "SKU format is invalid"
    )
    String sku,

    @Size(max = 255, message = "Note cannot exceed 255 characters")
    String note

) {
}
