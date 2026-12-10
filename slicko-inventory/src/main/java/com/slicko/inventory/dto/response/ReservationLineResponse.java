
package com.slicko.inventory.dto.response;

import com.slicko.inventory.enums.ReservationStatus;

import java.time.LocalDateTime;

public record ReservationLineResponse(

    Long reservationId,
    Long inventoryId,
    Long productId,
    Long sellerId,
    String sku,
    Integer quantity,
    ReservationStatus status,
    LocalDateTime expiresAt

) {
}
