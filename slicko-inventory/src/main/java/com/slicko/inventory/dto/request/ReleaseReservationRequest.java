
package com.slicko.inventory.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record ReleaseReservationRequest(

    @NotNull(message = "Order ID is required")
    @Positive(message = "Order ID must be positive")
    Long orderId,

    @NotBlank(message = "Release reason is required")
    @Size(max = 500, message = "Release reason cannot exceed 500 characters")
    String reason

) {
}
