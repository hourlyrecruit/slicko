package com.slicko.inventory.dto.response;

import java.util.UUID;

public record ReservationLineResponse(

    UUID reservationId,
    String sku,
    Integer quantity,
    String status

) {
}
