
package com.slicko.inventory.messaging.event;

import java.time.LocalDateTime;
import java.util.UUID;

public record ProductEvent(

    String eventId,

    UUID productId,

    String eventType,

    Boolean active,

    LocalDateTime occurredAt

) {
}
