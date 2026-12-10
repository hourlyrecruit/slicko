
package com.slicko.catalog.messaging.event;

import java.time.OffsetDateTime;
import java.util.UUID;

public record SellerLifecycleEvent(
    UUID eventId,
    String eventType,
    UUID sellerId,
    OffsetDateTime occurredAt
) {
}
