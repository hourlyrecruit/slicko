
package com.slicko.inventory.dto.response;

import com.slicko.inventory.enums.ReservationStatus;

import java.time.LocalDateTime;
import java.util.List;

public record ReservationResponse(

    Long orderId,
    String idempotencyKey,
    ReservationStatus status,
    List<ReservationLineResponse> items,
    LocalDateTime createdAt,
    LocalDateTime expiresAt

) {
}
