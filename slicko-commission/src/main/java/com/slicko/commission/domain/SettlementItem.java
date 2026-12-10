package com.slicko.commission.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;

/**
 * Links one ledger line to one settlement batch (table settlement_items).
 *
 * Two unique constraints protect the money: (settlement_id, seller_earning_id) and, more importantly,
 * seller_earning_id alone, so a ledger line can appear in at most one batch. Two admins racing to settle the
 * same earnings cannot both succeed: the database rejects the second insert.
 */
@Getter
@Entity
@Table(name = "settlement_items")
public class SettlementItem extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "settlement_id", nullable = false, updatable = false)
    private Settlement settlement;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "seller_earning_id", nullable = false, updatable = false)
    private SellerEarning sellerEarning;

    /** The portion of the ledger line settled here. Equal to the line's net amount in the MVP. */
    @Column(name = "amount_paise", nullable = false, updatable = false)
    private long amountPaise;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected SettlementItem() { /* for JPA */ }

    SettlementItem(Settlement settlement, SellerEarning sellerEarning) {
        this.settlement = settlement;
        this.sellerEarning = sellerEarning;
        this.amountPaise = sellerEarning.getNetAmountPaise();
    }

    @PrePersist
    void onCreate() { if (createdAt == null) createdAt = Instant.now(); }
}
