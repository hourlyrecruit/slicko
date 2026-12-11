package com.slicko.inventory.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record CreateStockRequest(

    @NotNull(message = "Product ID is required")
    UUID productId,

    @NotNull(message = "Seller ID is required")
    UUID sellerId,

    @NotBlank(message = "SKU is required")
    String sku,

    @NotNull(message = "Initial quantity is required")
    @Min(value = 0, message = "Initial quantity cannot be negative")
    Integer initialQuantity,

    @NotNull(message = "Low stock threshold is required")
    @Min(value = 0, message = "Low stock threshold cannot be negative")
    Integer lowStockThreshold

) {
}
