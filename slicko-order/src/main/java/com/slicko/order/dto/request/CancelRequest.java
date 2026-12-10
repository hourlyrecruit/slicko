package com.slicko.order.dto.request;

import com.slicko.order.enums.CancellationScope;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record CancelRequest(

    @NotNull(message = "Cancellation scope is required")
    CancellationScope scope,

    UUID sellerOrderId,

    @NotBlank(message = "Reason code is required")
    String reasonCode,

    String reason

) {
}
