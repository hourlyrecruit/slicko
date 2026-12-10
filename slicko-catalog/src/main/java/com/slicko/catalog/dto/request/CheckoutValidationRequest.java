package com.slicko.catalog.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

public record CheckoutValidationRequest(
        @NotEmpty(message = "lines must not be empty")
        List<@Valid CheckoutLine> lines
) {
    public record CheckoutLine(
            @NotNull(message = "sku is required") String sku,
            @NotNull(message = "quantity is required") Integer quantity,
            @NotNull(message = "sellerId is required") UUID sellerId
    ) {
    }
}
