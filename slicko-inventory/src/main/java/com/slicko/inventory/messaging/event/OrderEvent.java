
package com.slicko.inventory.messaging.event;

import java.time.LocalDateTime;

public record OrderEvent(

    String eventId,

    Long orderId,

    String orderStatus,

    LocalDateTime occurredAt

) {
}
