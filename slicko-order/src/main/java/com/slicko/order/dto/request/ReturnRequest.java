package com.slicko.order.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record ReturnRequest(

    @NotNull(message = "Order item ID is required")
    UUID orderItemId,

    @NotNull(message = "Quantity is required")
    @Min(value = 1, message = "Quantity must be at least 1")
    Integer quantity,

    @NotBlank(message = "Reason code is required")
    String reasonCode,

    String reason

) {
}
