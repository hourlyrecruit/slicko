package com.slicko.notification.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** Table notification_preferences (notification-service.md s4.4). Keyed by auth_user_id; no cross-database FK. */
@Entity
@Table(name = "notification_preferences")
public class NotificationPreference {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "auth_user_id", nullable = false, updatable = false)
    private UUID authUserId;
    @Column(name = "email_transactional", nullable = false)
    private boolean emailTransactional = true;     // cannot be disabled in the MVP
    @Column(name = "email_marketing", nullable = false)
    private boolean emailMarketing = false;        // explicit opt-in
    @Column(name = "order_updates", nullable = false)
    private boolean orderUpdates = true;
    @Column(name = "product_updates", nullable = false)
    private boolean productUpdates = true;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist void onCreate() { Instant n = Instant.now(); createdAt = n; updatedAt = n; }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }

    public Long getId() { return id; }
    public UUID getAuthUserId() { return authUserId; }
    public void setAuthUserId(UUID v) { this.authUserId = v; }
    public boolean isEmailTransactional() { return emailTransactional; }
    public boolean isEmailMarketing() { return emailMarketing; }
    public void setEmailMarketing(boolean v) { this.emailMarketing = v; }
    public boolean isOrderUpdates() { return orderUpdates; }
    public void setOrderUpdates(boolean v) { this.orderUpdates = v; }
    public boolean isProductUpdates() { return productUpdates; }
    public void setProductUpdates(boolean v) { this.productUpdates = v; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
