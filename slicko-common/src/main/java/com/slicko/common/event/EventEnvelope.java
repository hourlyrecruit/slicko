package com.slicko.common.event;

import java.time.Instant;
import java.util.UUID;

/** Envelope for ALL Kafka events (PDF s28). Additive changes only within a version. */
public record EventEnvelope<T>(UUID eventId, String eventType, int version, Instant occurredAt,
                               String correlationId, String causationId, String producer,
                               String aggregateId, T payload) {
    public static <T> EventEnvelope<T> of(String eventType, int version, String producer, String aggregateId,
                                          T payload, String causationId) {
        return new EventEnvelope<>(UUID.randomUUID(), eventType, version, Instant.now(),
                org.slf4j.MDC.get("correlationId"), causationId, producer, aggregateId, payload);
    }
}
