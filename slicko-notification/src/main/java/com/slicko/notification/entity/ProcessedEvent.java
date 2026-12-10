package com.slicko.notification.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** Standard technical table processed_events (database-overview.md s11.2). */
@Entity
@Table(name = "processed_events")
public class ProcessedEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "consumer_group", nullable = false, length = 128)
    private String consumerGroup;
    @Column(name = "event_id", nullable = false)
    private UUID eventId;
    @Column(name = "event_type", nullable = false, length = 64)
    private String eventType;
    @Column(name = "aggregate_id", length = 64)
    private String aggregateId;
    @Column(name = "processed_at", nullable = false)
    private Instant processedAt = Instant.now();

    protected ProcessedEvent() {}
    public ProcessedEvent(String consumerGroup, UUID eventId, String eventType, String aggregateId) {
        this.consumerGroup = consumerGroup; this.eventId = eventId; this.eventType = eventType; this.aggregateId = aggregateId;
    }
    public Long getId() { return id; }
    public String getConsumerGroup() { return consumerGroup; }
    public UUID getEventId() { return eventId; }
    public String getEventType() { return eventType; }
    public String getAggregateId() { return aggregateId; }
    public Instant getProcessedAt() { return processedAt; }
}
