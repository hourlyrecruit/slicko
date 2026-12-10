
package com.slicko.inventory.messaging.event;

import java.time.LocalDateTime;

public record InventoryEvent(

    String eventId,

    String eventType,

    LocalDateTime occurredAt,

    Long orderId,

    Long productId,

    Long sellerId,

    Long inventoryId,

    Integer quantity,

    String referenceId,

    String description

) {
}
