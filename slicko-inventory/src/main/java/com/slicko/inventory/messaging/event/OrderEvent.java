package com.slicko.inventory.messaging.event;

import java.time.LocalDateTime;
import java.util.UUID;

public record OrderEvent(

    String eventId,

    UUID orderId,

    String orderStatus,

    LocalDateTime occurredAt

) {
}
