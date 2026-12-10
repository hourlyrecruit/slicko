package com.slicko.order.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record CheckoutLineRequest(

    @NotBlank(message = "SKU is required")
    String sku,

    @NotNull(message = "Quantity is required")
    @Min(value = 1, message = "Minimum quantity is 1")
    @Max(value = 10, message = "Maximum quantity is 10")
    Integer quantity,

    @NotNull(message = "Seller ID is required")
    UUID sellerId

) {
}
