package com.slicko.commission.domain;

import com.slicko.commission.domain.enums.AdjustmentStatus;
import com.slicko.commission.domain.enums.AdjustmentType;
import com.slicko.common.error.BusinessRuleException;
import com.slicko.common.error.InvalidStateTransitionException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * The reason behind a ledger correction (table commission_adjustments, F-COM-04).
 *
 * For a refund or cancellation the amount is NEGATIVE and equals the commission portion given back.
 * For a manual or goodwill adjustment the sign says which way the seller's payable moves.
 * created_by is null when the system created it (a refund event), or the admin's id otherwise.
 */
@Getter
@Entity
@Table(name = "commission_adjustments")
public class CommissionAdjustment extends BaseEntity {

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId;

    @Column(name = "seller_id", nullable = false, updatable = false)
    private UUID sellerId;

    @Column(name = "seller_order_id", nullable = false, updatable = false)
    private UUID sellerOrderId;

    /** The Payment refund that caused this, when there is one. Pairs with the ledger reference_id. */
    @Column(name = "refund_id", updatable = false)
    private UUID refundId;

    @Enumerated(EnumType.STRING)
    @Column(name = "adjustment_type", nullable = false, length = 24, updatable = false)
    private AdjustmentType adjustmentType;

    @Column(name = "amount_paise", nullable = false, updatable = false)
    private long amountPaise;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", nullable = false, length = 3, updatable = false)
    private String currency;

    @Column(name = "reason", nullable = false, length = 255, updatable = false)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private AdjustmentStatus status;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "applied_at")
    private Instant appliedAt;

    protected CommissionAdjustment() { /* for JPA */ }

    /** An adjustment that takes effect immediately (the only kind the MVP creates). */
    public static CommissionAdjustment applied(UUID sellerId, UUID sellerOrderId, UUID refundId,
                                               AdjustmentType type, long signedAmountPaise, String currency,
                                               String reason, UUID createdBy, Instant now) {
        if (signedAmountPaise == 0) throw new BusinessRuleException("An adjustment must not be zero");
        if (reason == null || reason.isBlank()) throw new BusinessRuleException("An adjustment needs a reason");
        if (reason.length() > 255) throw new BusinessRuleException("reason must be at most 255 characters");

        CommissionAdjustment a = new CommissionAdjustment();
        a.publicId = UUID.randomUUID();
        a.sellerId = sellerId;
        a.sellerOrderId = sellerOrderId;
        a.refundId = refundId;
        a.adjustmentType = type;
        a.amountPaise = signedAmountPaise;
        a.currency = currency;
        a.reason = reason.strip();
        a.status = AdjustmentStatus.APPLIED;
        a.createdBy = createdBy;
        a.appliedAt = now;
        return a;
    }

    /** Marks an applied adjustment as undone (a new offsetting adjustment is posted separately). */
    public void markReversed() {
        if (status != AdjustmentStatus.APPLIED) {
            throw new InvalidStateTransitionException("Adjustment " + publicId + " is " + status + ", not APPLIED");
        }
        this.status = AdjustmentStatus.REVERSED;
    }

    @PrePersist
    void onCreate() {
        if (publicId == null) publicId = UUID.randomUUID();
        if (createdAt == null) createdAt = Instant.now();
    }
}
