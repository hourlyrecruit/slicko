
package com.slicko.inventory.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

public record ReserveRequest(

    @NotNull(message = "Order ID is required")
    @Positive(message = "Order ID must be positive")
    Long orderId,

    @NotBlank(message = "Idempotency key is required")
    @Size(max = 100, message = "Idempotency key cannot exceed 100 characters")
    String idempotencyKey,

    @NotEmpty(message = "At least one reservation line is required")
    @Valid
    List<ReservationLineRequest> items,

    @NotNull(message = "Reservation expiry time is required")
    LocalDateTime expiresAt

) {
}
