
package com.slicko.inventory.messaging.event;

import java.time.LocalDateTime;

public record SellerLifecycleEvent(

    String eventId,

    Long sellerId,

    String eventType,

    Boolean active,

    LocalDateTime occurredAt

) {
}
