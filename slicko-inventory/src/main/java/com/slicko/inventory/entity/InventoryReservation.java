package com.slicko.inventory.entity;

import com.slicko.inventory.enums.ReservationStatus;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
    name = "inventory_reservations",
    indexes = {
        @Index(name = "idx_reservation_order_id", columnList = "order_id"),
        @Index(name = "idx_reservation_status", columnList = "status"),
        @Index(name = "idx_reservation_expiry", columnList = "expires_at")
    }
)
public class InventoryReservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Public reservation id used by the order service to commit or release one line. */
    @Column(name = "public_id", nullable = false, unique = true, updatable = false)
    private UUID publicId;

    /** Idempotency key of the reserve request; every line of one request shares it. */
    @Column(name = "reservation_key", nullable = false, length = 100, updatable = false)
    private String reservationKey;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "inventory_id", nullable = false)
    private Inventory inventory;

    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;

    @Column(name = "sku", nullable = false, length = 100, updatable = false)
    private String sku;

    @Column(name = "quantity", nullable = false)
    private Integer quantity;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private ReservationStatus status = ReservationStatus.RESERVED;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public InventoryReservation() {
    }

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
        if (this.publicId == null) {
            this.publicId = UUID.randomUUID();
        }
        validate();
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
        validate();
    }

    private void validate() {
        if (quantity == null || quantity <= 0) {
            throw new IllegalStateException("Reservation quantity must be greater than zero");
        }
        if (orderId == null) {
            throw new IllegalStateException("Order ID cannot be null");
        }
        if (reservationKey == null || reservationKey.isBlank()) {
            throw new IllegalStateException("Reservation key cannot be null");
        }
        if (sku == null || sku.isBlank()) {
            throw new IllegalStateException("SKU cannot be null");
        }
        if (expiresAt == null) {
            throw new IllegalStateException("Reservation expiry time cannot be null");
        }
        if (status == null) {
            throw new IllegalStateException("Reservation status cannot be null");
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public UUID getPublicId() {
        return publicId;
    }

    public void setPublicId(UUID publicId) {
        this.publicId = publicId;
    }

    public String getReservationKey() {
        return reservationKey;
    }

    public void setReservationKey(String reservationKey) {
        this.reservationKey = reservationKey;
    }

    public Inventory getInventory() {
        return inventory;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public void setOrderId(UUID orderId) {
        this.orderId = orderId;
    }

    public String getSku() {
        return sku;
    }

    public void setSku(String sku) {
        this.sku = sku;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public void setQuantity(Integer quantity) {
        this.quantity = quantity;
    }

    public ReservationStatus getStatus() {
        return status;
    }

    public void setStatus(ReservationStatus status) {
        this.status = status;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
