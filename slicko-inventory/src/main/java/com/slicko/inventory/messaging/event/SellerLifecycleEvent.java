package com.slicko.inventory.messaging.event;

import java.time.LocalDateTime;
import java.util.UUID;

public record SellerLifecycleEvent(

    String eventId,

    UUID sellerId,

    String eventType,

    Boolean active,

    LocalDateTime occurredAt

) {
}
