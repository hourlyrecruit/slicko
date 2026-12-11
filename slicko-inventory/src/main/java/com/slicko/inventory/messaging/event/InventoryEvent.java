
package com.slicko.inventory.messaging.event;

import java.time.LocalDateTime;
import java.util.UUID;

public record InventoryEvent(

    String eventId,

    String eventType,

    LocalDateTime occurredAt,

    Long orderId,

    UUID productId,

    Long sellerId,

    Long inventoryId,

    Integer quantity,

    String referenceId,

    String description

) {
}
