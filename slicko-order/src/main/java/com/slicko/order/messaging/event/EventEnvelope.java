package com.slicko.order.messaging.event;

import java.time.Instant;
import java.util.UUID;

public record EventEnvelope<T>(
    UUID eventId,
    String eventType,
    UUID aggregateId,
    Instant occurredAt,
    int version,
    String correlationId,
    T payload
) {
}
