package com.slicko.inventory.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

public record ReserveRequest(

    @NotNull(message = "Order ID is required")
    UUID orderId,

    @NotNull(message = "Reservation TTL is required")
    @Min(value = 1, message = "TTL must be at least 1 minute")
    @Max(value = 1440, message = "TTL cannot exceed 1440 minutes")
    Integer ttlMinutes,

    @NotEmpty(message = "At least one reservation line is required")
    @Valid
    List<ReservationLineRequest> lines

) {
}
