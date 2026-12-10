package com.slicko.commission.domain;

import com.slicko.commission.domain.enums.CommissionStatus;
import com.slicko.common.error.BusinessRuleException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * The commission taken on one seller order (table seller_commissions, F-COM-02).
 *
 * seller_order_id is UNIQUE: that constraint, not application code, is what makes calculation idempotent
 * when Kafka delivers SELLER_ORDER_CONFIRMED twice. Everything about the calculation is frozen at creation.
 */
@Getter
@Entity
@Table(name = "seller_commissions")
public class SellerCommission extends BaseEntity {

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId;

    @Column(name = "seller_order_id", nullable = false, updatable = false)
    private UUID sellerOrderId;

    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;

    @Column(name = "seller_id", nullable = false, updatable = false)
    private UUID sellerId;

    /** The rule that won. SET NULL if the rule row is ever removed; the snapshot below still tells the story. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "rule_id")
    private CommissionRule rule;

    /**
     * Frozen copy of the rule (and the inputs) used for this calculation, as JSON text.
     * Immutable after creation (business validation 2), hence updatable = false.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "rule_snapshot", nullable = false, updatable = false)
    private String ruleSnapshot;

    /** The base the rate was applied to, in paise. */
    @Column(name = "gross_amount_paise", nullable = false, updatable = false)
    private long grossAmountPaise;

    /**
     * What the customer paid the platform for this seller order (subtotal - discount + tax + shipping).
     * Needed later: a refund reverses commission in proportion refund / seller-order total.
     * Added by V2__seller_order_total_and_settlement_number.sql.
     */
    @Column(name = "seller_order_total_paise", nullable = false, updatable = false)
    private long sellerOrderTotalPaise;

    @Column(name = "commission_rate_bps", nullable = false, updatable = false)
    private int commissionRateBps;

    @Column(name = "commission_amount_paise", nullable = false, updatable = false)
    private long commissionAmountPaise;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", nullable = false, length = 3, updatable = false)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 12)
    private CommissionStatus status;

    @Column(name = "calculated_at", nullable = false, updatable = false)
    private Instant calculatedAt;

    @Column(name = "reversed_at")
    private Instant reversedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SellerCommission() { /* for JPA */ }

    public static SellerCommission calculated(UUID sellerOrderId, UUID orderId, UUID sellerId,
                                              CommissionRule rule, String ruleSnapshotJson,
                                              long grossAmountPaise, long sellerOrderTotalPaise,
                                              int commissionRateBps, long commissionAmountPaise,
                                              String currency, Instant calculatedAt) {
        if (grossAmountPaise <= 0) throw new BusinessRuleException("Gross amount must be greater than zero");
        if (commissionAmountPaise < 0 || commissionAmountPaise > grossAmountPaise) {
            throw new BusinessRuleException("Commission must be between zero and the gross amount");
        }
        if (sellerOrderTotalPaise <= 0) {
            throw new BusinessRuleException("Seller order total must be greater than zero");
        }
        if (commissionRateBps < 0 || commissionRateBps > CommissionRule.MAX_RATE_BPS) {
            throw new BusinessRuleException("Commission rate is out of range");
        }

        SellerCommission c = new SellerCommission();
        c.publicId = UUID.randomUUID();
        c.sellerOrderId = sellerOrderId;
        c.orderId = orderId;
        c.sellerId = sellerId;
        c.rule = rule;
        c.ruleSnapshot = ruleSnapshotJson;
        c.grossAmountPaise = grossAmountPaise;
        c.sellerOrderTotalPaise = sellerOrderTotalPaise;
        c.commissionRateBps = commissionRateBps;
        c.commissionAmountPaise = commissionAmountPaise;
        c.currency = currency;
        c.status = CommissionStatus.CALCULATED;
        c.calculatedAt = calculatedAt;
        return c;
    }

    // ---- behaviour ----

    /** What the seller keeps before any reversal: gross minus commission. */
    public long payablePaise() { return grossAmountPaise - commissionAmountPaise; }

    /** Part of the commission has been given back. */
    public void markAdjusted() {
        if (status == CommissionStatus.CALCULATED) status = CommissionStatus.ADJUSTED;
    }

    /** All of the commission has been given back. Terminal. */
    public void markReversed(Instant when) {
        this.status = CommissionStatus.REVERSED;
        this.reversedAt = when;
    }

    // ---- lifecycle ----

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (publicId == null) publicId = UUID.randomUUID();
        if (createdAt == null) createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() { updatedAt = Instant.now(); }
}
