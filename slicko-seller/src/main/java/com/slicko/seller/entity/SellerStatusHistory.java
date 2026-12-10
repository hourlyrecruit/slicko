package com.slicko.seller.entity;

import com.slicko.seller.enums.SellerStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Append-only audit of every seller status change, with actor and reason. */
@Entity
@Table(name = "seller_status_history")
public class SellerStatusHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "seller_id", nullable = false)
    private Seller seller;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 20)
    private SellerStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false, length = 20)
    private SellerStatus toStatus;

    @Column(name = "reason_code", length = 40)
    private String reasonCode;

    @Column(name = "reason", length = 500)
    private String reason;

    @Column(name = "actor_auth_user_id")
    private UUID actorAuthUserId;

    @Column(name = "actor_role", length = 20)
    private String actorRole;

    @Column(name = "correlation_id", length = 64)
    private String correlationId;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (occurredAt == null) occurredAt = now;
        if (createdAt == null) createdAt = now;
    }

    public Long getId() { return id; }
    public Seller getSeller() { return seller; }
    public void setSeller(Seller seller) { this.seller = seller; }
    public SellerStatus getFromStatus() { return fromStatus; }
    public void setFromStatus(SellerStatus fromStatus) { this.fromStatus = fromStatus; }
    public SellerStatus getToStatus() { return toStatus; }
    public void setToStatus(SellerStatus toStatus) { this.toStatus = toStatus; }
    public String getReasonCode() { return reasonCode; }
    public void setReasonCode(String reasonCode) { this.reasonCode = reasonCode; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public UUID getActorAuthUserId() { return actorAuthUserId; }
    public void setActorAuthUserId(UUID actorAuthUserId) { this.actorAuthUserId = actorAuthUserId; }
    public String getActorRole() { return actorRole; }
    public void setActorRole(String actorRole) { this.actorRole = actorRole; }
    public String getCorrelationId() { return correlationId; }
    public void setCorrelationId(String correlationId) { this.correlationId = correlationId; }
    public Instant getOccurredAt() { return occurredAt; }
}
