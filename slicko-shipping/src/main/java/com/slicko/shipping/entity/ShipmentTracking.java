package com.slicko.shipping.entity;

import com.slicko.shipping.enums.ShipmentSource;
import com.slicko.shipping.enums.TrackingEventCode;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.ColumnTransformer;

/** Table shipment_tracking (shipping-service.md s4.2). Append-only. */
@Entity
@Table(name = "shipment_tracking")
public class ShipmentTracking {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "shipment_id", nullable = false, updatable = false)
    private Long shipmentId;
    @Enumerated(EnumType.STRING)
    @Column(name = "tracking_event_code", nullable = false, updatable = false, length = 32)
    private TrackingEventCode trackingEventCode;
    @Column(name = "status_after", length = 20)
    private String statusAfter;
    @Column(length = 255)
    private String description;
    @Column(length = 160)
    private String location;
    @Column(name = "carrier_timestamp", nullable = false)
    private Instant carrierTimestamp;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private ShipmentSource source = ShipmentSource.SELLER;
    @Column(name = "dedupe_key", nullable = false, updatable = false, length = 140)
    private String dedupeKey;
    @Column(name = "raw_payload", columnDefinition = "jsonb")
    @ColumnTransformer(write = "?::jsonb")
    private String rawPayload;
    @Column(name = "recorded_by")
    private UUID recordedBy;
    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    @PrePersist void onCreate() { if (recordedAt == null) recordedAt = Instant.now(); }

    public Long getId() { return id; }
    public Long getShipmentId() { return shipmentId; }
    public void setShipmentId(Long v) { this.shipmentId = v; }
    public TrackingEventCode getTrackingEventCode() { return trackingEventCode; }
    public void setTrackingEventCode(TrackingEventCode v) { this.trackingEventCode = v; }
    public String getStatusAfter() { return statusAfter; }
    public void setStatusAfter(String v) { this.statusAfter = v; }
    public String getDescription() { return description; }
    public void setDescription(String v) { this.description = v; }
    public String getLocation() { return location; }
    public void setLocation(String v) { this.location = v; }
    public Instant getCarrierTimestamp() { return carrierTimestamp; }
    public void setCarrierTimestamp(Instant v) { this.carrierTimestamp = v; }
    public ShipmentSource getSource() { return source; }
    public void setSource(ShipmentSource v) { this.source = v; }
    public String getDedupeKey() { return dedupeKey; }
    public void setDedupeKey(String v) { this.dedupeKey = v; }
    public String getRawPayload() { return rawPayload; }
    public void setRawPayload(String v) { this.rawPayload = v; }
    public UUID getRecordedBy() { return recordedBy; }
    public void setRecordedBy(UUID v) { this.recordedBy = v; }
    public Instant getRecordedAt() { return recordedAt; }
}
