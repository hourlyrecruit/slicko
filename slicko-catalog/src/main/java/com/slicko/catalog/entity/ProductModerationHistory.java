
package com.slicko.catalog.entity;

import jakarta.persistence.*;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(
    name = "product_moderation_history",
    indexes = {
        @Index(
            name = "idx_moderation_history_product",
            columnList = "product_id"
        ),
        @Index(
            name = "idx_moderation_history_occurred_at",
            columnList = "occurred_at"
        ),
        @Index(
            name = "idx_moderation_history_actor",
            columnList = "actor_auth_user_id"
        )
    }
)
public class ProductModerationHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(name = "from_status", length = 24)
    private String fromStatus;

    @Column(name = "to_status", nullable = false, length = 24)
    private String toStatus;

    @Column(name = "actor_auth_user_id")
    private UUID actorAuthUserId;

    @Column(name = "actor_role", length = 20)
    private String actorRole;

    @Column(name = "reason_code", length = 40)
    private String reasonCode;

    @Column(length = 500)
    private String reason;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private OffsetDateTime occurredAt;

    @Column(name = "correlation_id", length = 64)
    private String correlationId;

    public ProductModerationHistory() {
        // Required by JPA
    }

    @PrePersist
    protected void onCreate() {
        if (occurredAt == null) {
            occurredAt = OffsetDateTime.now(ZoneOffset.UTC);
        }
    }

    public Long getId() {
        return id;
    }

    public Product getProduct() {
        return product;
    }

    public void setProduct(Product product) {
        this.product = product;
    }

    public String getFromStatus() {
        return fromStatus;
    }

    public void setFromStatus(String fromStatus) {
        this.fromStatus = fromStatus;
    }

    public String getToStatus() {
        return toStatus;
    }

    public void setToStatus(String toStatus) {
        this.toStatus = toStatus;
    }

    public UUID getActorAuthUserId() {
        return actorAuthUserId;
    }

    public void setActorAuthUserId(UUID actorAuthUserId) {
        this.actorAuthUserId = actorAuthUserId;
    }

    public String getActorRole() {
        return actorRole;
    }

    public void setActorRole(String actorRole) {
        this.actorRole = actorRole;
    }

    public String getReasonCode() {
        return reasonCode;
    }

    public void setReasonCode(String reasonCode) {
        this.reasonCode = reasonCode;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public OffsetDateTime getOccurredAt() {
        return occurredAt;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public void setCorrelationId(String correlationId) {
        this.correlationId = correlationId;
    }
}
