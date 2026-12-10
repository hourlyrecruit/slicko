
package com.slicko.inventory.messaging.event;

import java.time.LocalDateTime;

public record ProductEvent(

    String eventId,

    Long productId,

    String eventType,

    Boolean active,

    LocalDateTime occurredAt

) {
}
