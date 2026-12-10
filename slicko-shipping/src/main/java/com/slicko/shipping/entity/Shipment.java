package com.slicko.shipping.entity;

import com.slicko.shipping.enums.FulfilmentType;
import com.slicko.shipping.enums.ShipmentStatus;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Table shipments (shipping-service.md s4.1). */
@Entity
@Table(name = "shipments")
public class Shipment {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId;
    @Column(name = "shipment_number", nullable = false, updatable = false, length = 32)
    private String shipmentNumber;
    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;
    @Column(name = "seller_order_id", nullable = false, updatable = false)
    private UUID sellerOrderId;
    @Column(name = "seller_id", nullable = false, updatable = false)
    private UUID sellerId;
    @Enumerated(EnumType.STRING)
    @Column(name = "fulfilment_type", nullable = false, updatable = false, length = 20)
    private FulfilmentType fulfilmentType;
    @Column(name = "carrier_name", length = 80)
    private String carrierName;
    @Column(name = "carrier_code", length = 40)
    private String carrierCode;
    @Column(name = "tracking_number", length = 64)
    private String trackingNumber;
    @Column(name = "tracking_url", length = 512)
    private String trackingUrl;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ShipmentStatus status = ShipmentStatus.CREATED;
    @Column(name = "shipped_at")
    private Instant shippedAt;
    @Column(name = "estimated_delivery_date")
    private LocalDate estimatedDeliveryDate;
    @Column(name = "delivered_at")
    private Instant deliveredAt;
    @Column(name = "created_by", updatable = false)
    private UUID createdBy;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
    @Version
    @Column(nullable = false)
    private Long version;

    @PrePersist void onCreate() {
        Instant now = Instant.now();
        if (publicId == null) publicId = UUID.randomUUID();
        createdAt = now; updatedAt = now;
    }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }

    public Long getId() { return id; }
    public UUID getPublicId() { return publicId; }
    public void setPublicId(UUID v) { this.publicId = v; }
    public String getShipmentNumber() { return shipmentNumber; }
    public void setShipmentNumber(String v) { this.shipmentNumber = v; }
    public UUID getOrderId() { return orderId; }
    public void setOrderId(UUID v) { this.orderId = v; }
    public UUID getSellerOrderId() { return sellerOrderId; }
    public void setSellerOrderId(UUID v) { this.sellerOrderId = v; }
    public UUID getSellerId() { return sellerId; }
    public void setSellerId(UUID v) { this.sellerId = v; }
    public FulfilmentType getFulfilmentType() { return fulfilmentType; }
    public void setFulfilmentType(FulfilmentType v) { this.fulfilmentType = v; }
    public String getCarrierName() { return carrierName; }
    public void setCarrierName(String v) { this.carrierName = v; }
    public String getCarrierCode() { return carrierCode; }
    public void setCarrierCode(String v) { this.carrierCode = v; }
    public String getTrackingNumber() { return trackingNumber; }
    public void setTrackingNumber(String v) { this.trackingNumber = v; }
    public String getTrackingUrl() { return trackingUrl; }
    public void setTrackingUrl(String v) { this.trackingUrl = v; }
    public ShipmentStatus getStatus() { return status; }
    public void setStatus(ShipmentStatus v) { this.status = v; }
    public Instant getShippedAt() { return shippedAt; }
    public void setShippedAt(Instant v) { this.shippedAt = v; }
    public LocalDate getEstimatedDeliveryDate() { return estimatedDeliveryDate; }
    public void setEstimatedDeliveryDate(LocalDate v) { this.estimatedDeliveryDate = v; }
    public Instant getDeliveredAt() { return deliveredAt; }
    public void setDeliveredAt(Instant v) { this.deliveredAt = v; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID v) { this.createdBy = v; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Long getVersion() { return version; }
}
