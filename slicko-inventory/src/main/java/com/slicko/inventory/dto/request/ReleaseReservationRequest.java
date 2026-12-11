package com.slicko.inventory.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ReleaseReservationRequest(

    @NotBlank(message = "Release reason is required")
    @Size(max = 500, message = "Release reason cannot exceed 500 characters")
    String reason

) {
}
