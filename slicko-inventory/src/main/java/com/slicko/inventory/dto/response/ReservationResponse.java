package com.slicko.inventory.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ReservationResponse(

    UUID orderId,
    String status,
    Instant expiresAt,
    List<ReservationLineResponse> reservations

) {
}
