
package com.slicko.catalog.messaging.event;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

public record CatalogEvent(
    UUID eventId,
    String eventType,
    OffsetDateTime occurredAt,
    UUID productId,
    UUID sellerId,
    Map<String, Object> payload
) {
}
