package com.slicko.shipping.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** Table delivery_status_history (shipping-service.md s4.3). Insert-only. */
@Entity
@Table(name = "delivery_status_history")
public class DeliveryStatusHistory {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "shipment_id", nullable = false, updatable = false)
    private Long shipmentId;
    @Column(name = "from_status", length = 20)
    private String fromStatus;
    @Column(name = "to_status", nullable = false, length = 20)
    private String toStatus;
    @Column(name = "actor_auth_user_id")
    private UUID actorAuthUserId;
    @Column(name = "actor_role", length = 20)
    private String actorRole;
    @Column(length = 255)
    private String note;
    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist void onCreate() {
        Instant now = Instant.now();
        if (occurredAt == null) occurredAt = now;
        createdAt = now;
    }

    public Long getId() { return id; }
    public Long getShipmentId() { return shipmentId; }
    public void setShipmentId(Long v) { this.shipmentId = v; }
    public String getFromStatus() { return fromStatus; }
    public void setFromStatus(String v) { this.fromStatus = v; }
    public String getToStatus() { return toStatus; }
    public void setToStatus(String v) { this.toStatus = v; }
    public UUID getActorAuthUserId() { return actorAuthUserId; }
    public void setActorAuthUserId(UUID v) { this.actorAuthUserId = v; }
    public String getActorRole() { return actorRole; }
    public void setActorRole(String v) { this.actorRole = v; }
    public String getNote() { return note; }
    public void setNote(String v) { this.note = v; }
    public Instant getOccurredAt() { return occurredAt; }
    public void setOccurredAt(Instant v) { this.occurredAt = v; }
    public Instant getCreatedAt() { return createdAt; }
}
