package com.slicko.commission.domain;

import com.slicko.commission.domain.enums.EarningEntryType;
import com.slicko.commission.domain.enums.EarningStatus;
import com.slicko.commission.domain.enums.ReferenceType;
import com.slicko.common.error.BusinessRuleException;
import com.slicko.common.error.ConflictException;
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
 * One line of the seller earnings ledger (table seller_earnings).
 *
 * The ledger is append-only: the money columns are never updated. Corrections are new lines with a negative
 * net. Only the "payability" fields (status, eligible_at, settled_at, settlement_id) change over time.
 *
 * <pre>
 *  entry type              gross   commission   net
 *  SALE                    +g      0            +g
 *  COMMISSION              0       +c           -c
 *  REFUND_REVERSAL         0       0            -(reversed gross - reversed commission)
 *  CANCELLATION_REVERSAL   0       0            -(payable portion)
 *  ADJUSTMENT              0       0            signed amount
 * </pre>
 *
 * The seller's payable is the sum of net_amount_paise over the entries that are not REVERSED.
 */
@Getter
@Entity
@Table(name = "seller_earnings")
public class SellerEarning extends BaseEntity {

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId;

    @Column(name = "seller_id", nullable = false, updatable = false)
    private UUID sellerId;

    @Column(name = "seller_order_id", nullable = false, updatable = false)
    private UUID sellerOrderId;

    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false, length = 24, updatable = false)
    private EarningEntryType entryType;

    @Column(name = "gross_amount_paise", nullable = false, updatable = false)
    private long grossAmountPaise;

    @Column(name = "commission_amount_paise", nullable = false, updatable = false)
    private long commissionAmountPaise;

    /** Signed. Carries the amount for reversal and adjustment lines; zero for SALE and COMMISSION. */
    @Column(name = "adjustment_amount_paise", nullable = false, updatable = false)
    private long adjustmentAmountPaise;

    /** What this line adds to (or takes from) the seller's payable. Can be negative. */
    @Column(name = "net_amount_paise", nullable = false, updatable = false)
    private long netAmountPaise;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", nullable = false, length = 3, updatable = false)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private EarningStatus status;

    @Column(name = "eligible_at")
    private Instant eligibleAt;

    @Column(name = "settled_at")
    private Instant settledAt;

    /** public_id of the settlement that currently owns this line; null while it is free to be settled. */
    @Column(name = "settlement_id")
    private UUID settlementId;

    @Enumerated(EnumType.STRING)
    @Column(name = "reference_type", length = 24, updatable = false)
    private ReferenceType referenceType;

    /** Part of the uniqueness key (seller_order_id, entry_type, reference_id): what makes a repost a no-op. */
    @Column(name = "reference_id", updatable = false)
    private UUID referenceId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected SellerEarning() { /* for JPA */ }

    // ---- factories: one per kind of ledger line ----

    /** SALE: what the seller earned before commission. */
    public static SellerEarning sale(UUID sellerId, UUID sellerOrderId, UUID orderId, long grossPaise,
                                     String currency, UUID commissionPublicId) {
        if (grossPaise <= 0) throw new BusinessRuleException("Sale amount must be greater than zero");
        return new SellerEarning(sellerId, sellerOrderId, orderId, EarningEntryType.SALE,
            grossPaise, 0, 0, grossPaise, currency, ReferenceType.COMMISSION, commissionPublicId);
    }

    /** COMMISSION: the platform fee, a negative line against the sale. */
    public static SellerEarning commission(UUID sellerId, UUID sellerOrderId, UUID orderId, long commissionPaise,
                                           String currency, UUID commissionPublicId) {
        if (commissionPaise < 0) throw new BusinessRuleException("Commission must not be negative");
        return new SellerEarning(sellerId, sellerOrderId, orderId, EarningEntryType.COMMISSION,
            0, commissionPaise, 0, -commissionPaise, currency, ReferenceType.COMMISSION, commissionPublicId);
    }

    /**
     * REFUND_REVERSAL or CANCELLATION_REVERSAL: reduces the seller's payable.
     *
     * @param payableReductionPaise a POSITIVE magnitude (reversed gross minus reversed commission);
     *                              the stored net is its negative
     * @param referenceId           refund id or cancellation id; makes a duplicate event post nothing
     */
    public static SellerEarning reversal(EarningEntryType type, UUID sellerId, UUID sellerOrderId, UUID orderId,
                                         long payableReductionPaise, String currency,
                                         ReferenceType referenceType, UUID referenceId) {
        if (type == null || !type.isReversal()) throw new BusinessRuleException("Not a reversal entry type: " + type);
        if (payableReductionPaise < 0) throw new BusinessRuleException("Reversal magnitude must not be negative");
        if (referenceId == null) throw new BusinessRuleException("A reversal needs a reference id for idempotency");
        return new SellerEarning(sellerId, sellerOrderId, orderId, type,
            0, 0, -payableReductionPaise, -payableReductionPaise, currency, referenceType, referenceId);
    }

    /** ADJUSTMENT: manual correction. Positive pays the seller more, negative less. */
    public static SellerEarning adjustment(UUID sellerId, UUID sellerOrderId, UUID orderId, long signedPaise,
                                           String currency, UUID adjustmentPublicId) {
        if (signedPaise == 0) throw new BusinessRuleException("An adjustment must not be zero");
        return new SellerEarning(sellerId, sellerOrderId, orderId, EarningEntryType.ADJUSTMENT,
            0, 0, signedPaise, signedPaise, currency, ReferenceType.MANUAL, adjustmentPublicId);
    }

    private SellerEarning(UUID sellerId, UUID sellerOrderId, UUID orderId, EarningEntryType type,
                          long gross, long commission, long adjustment, long net, String currency,
                          ReferenceType referenceType, UUID referenceId) {
        this.publicId = UUID.randomUUID();
        this.sellerId = sellerId;
        this.sellerOrderId = sellerOrderId;
        this.orderId = orderId;
        this.entryType = type;
        this.grossAmountPaise = gross;
        this.commissionAmountPaise = commission;
        this.adjustmentAmountPaise = adjustment;
        this.netAmountPaise = net;
        this.currency = currency;
        this.status = EarningStatus.PENDING;
        this.referenceType = referenceType;
        this.referenceId = referenceId;
    }

    // ---- payability transitions ----

    /**
     * PENDING -> ELIGIBLE. Returns false (and changes nothing) when the line is not PENDING, so a duplicate
     * ORDER_DELIVERED event is harmless.
     */
    public boolean markEligible(Instant when) {
        if (status != EarningStatus.PENDING) return false;
        this.status = EarningStatus.ELIGIBLE;
        this.eligibleAt = when;
        return true;
    }

    /** Claims this line for a settlement batch. A line belongs to at most one batch. */
    public void allocateTo(UUID settlementPublicId) {
        if (status != EarningStatus.ELIGIBLE) {
            throw new InvalidStateTransitionException("Ledger entry " + publicId + " is " + status + ", not ELIGIBLE");
        }
        if (settlementId != null) {
            throw new ConflictException("Ledger entry " + publicId + " is already allocated to a settlement");
        }
        this.settlementId = settlementPublicId;
    }

    /** Gives the line back (batch cancelled). Not allowed once it has been settled. */
    public void releaseFromSettlement() {
        if (status != EarningStatus.ELIGIBLE) {
            throw new InvalidStateTransitionException("Ledger entry " + publicId + " is " + status + " and cannot be released");
        }
        this.settlementId = null;
    }

    /** ELIGIBLE and allocated -> SETTLED, when the batch is marked paid. */
    public void markSettled(Instant when) {
        if (status != EarningStatus.ELIGIBLE || settlementId == null) {
            throw new InvalidStateTransitionException("Ledger entry " + publicId + " cannot be settled from " + status);
        }
        this.status = EarningStatus.SETTLED;
        this.settledAt = when;
    }

    /** Voids a line that was never paid out (for example a fully cancelled order before delivery). */
    public void markReversed() {
        if (status == EarningStatus.SETTLED || settlementId != null) {
            throw new InvalidStateTransitionException("Ledger entry " + publicId + " is already part of a settlement");
        }
        this.status = EarningStatus.REVERSED;
    }

    public boolean isAllocated() { return settlementId != null; }

    // ---- lifecycle ----

    @PrePersist
    void onCreate() {
        if (publicId == null) publicId = UUID.randomUUID();
        if (createdAt == null) createdAt = Instant.now();
    }
}
