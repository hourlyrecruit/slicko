package com.slicko.commission.domain;

import com.slicko.commission.domain.enums.CalculationBase;
import com.slicko.commission.domain.enums.RuleScope;
import com.slicko.commission.domain.enums.RuleStatus;
import com.slicko.common.error.BusinessRuleException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;

/**
 * A commission rule (table commission_rules, F-COM-01).
 *
 * A rule is never edited in a way that changes past results: every seller_commissions row keeps its own
 * frozen snapshot. Changing a rate means closing the old rule (effective_to) and inserting a new one.
 */
@Getter
@Entity
@Table(name = "commission_rules")
public class CommissionRule extends BaseEntity {

    public static final int MAX_RATE_BPS = 5000;

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope", nullable = false, length = 12, updatable = false)
    private RuleScope scope;

    /** External reference to catalog_db. Required for CATEGORY, forbidden otherwise. No foreign key. */
    @Column(name = "category_id", updatable = false)
    private UUID categoryId;

    /** External reference to seller_db. Required for SELLER, forbidden otherwise. No foreign key. */
    @Column(name = "seller_id", updatable = false)
    private UUID sellerId;

    /** Basis points: 1250 = 12.50%. */
    @Column(name = "rate_bps", nullable = false)
    private int rateBps;

    @Enumerated(EnumType.STRING)
    @Column(name = "calculation_base", nullable = false, length = 32)
    private CalculationBase calculationBase;

    /** Floor on the commission amount, in paise. Null = no floor. */
    @Column(name = "min_fee_paise")
    private Long minFeePaise;

    /** Cap on the commission amount, in paise. Null = no cap. */
    @Column(name = "max_fee_paise")
    private Long maxFeePaise;

    @Column(name = "effective_from", nullable = false)
    private Instant effectiveFrom;

    /** Exclusive end. Null = open-ended. */
    @Column(name = "effective_to")
    private Instant effectiveTo;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private RuleStatus status;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "notes", length = 500)
    private String notes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CommissionRule() { /* for JPA */ }

    /** Builds a new ACTIVE rule after checking every rule the database also enforces. */
    public static CommissionRule create(RuleScope scope, UUID categoryId, UUID sellerId, int rateBps,
                                        CalculationBase base, Long minFeePaise, Long maxFeePaise,
                                        Instant effectiveFrom, Instant effectiveTo, UUID createdBy, String notes) {
        if (scope == null) throw new BusinessRuleException("scope is required");
        if (base == null) throw new BusinessRuleException("calculationBase is required");
        if (effectiveFrom == null) throw new BusinessRuleException("effectiveFrom is required");
        validateTarget(scope, categoryId, sellerId);
        if (rateBps < 0 || rateBps > MAX_RATE_BPS) {
            throw new BusinessRuleException("rateBps must be between 0 and " + MAX_RATE_BPS);
        }
        if (minFeePaise != null && minFeePaise < 0) throw new BusinessRuleException("minFeePaise must not be negative");
        if (maxFeePaise != null && maxFeePaise < (minFeePaise == null ? 0 : minFeePaise)) {
            throw new BusinessRuleException("maxFeePaise must not be below minFeePaise");
        }
        if (effectiveTo != null && !effectiveTo.isAfter(effectiveFrom)) {
            throw new BusinessRuleException("effectiveTo must be after effectiveFrom");
        }

        CommissionRule rule = new CommissionRule();
        rule.publicId = UUID.randomUUID();
        rule.scope = scope;
        rule.categoryId = categoryId;
        rule.sellerId = sellerId;
        rule.rateBps = rateBps;
        rule.calculationBase = base;
        rule.minFeePaise = minFeePaise;
        rule.maxFeePaise = maxFeePaise;
        rule.effectiveFrom = effectiveFrom;
        rule.effectiveTo = effectiveTo;
        rule.status = RuleStatus.ACTIVE;
        rule.createdBy = createdBy;
        rule.notes = notes;
        return rule;
    }

    /** GLOBAL needs no target, CATEGORY needs a category only, SELLER needs a seller only. */
    private static void validateTarget(RuleScope scope, UUID categoryId, UUID sellerId) {
        boolean ok = switch (scope) {
            case GLOBAL   -> categoryId == null && sellerId == null;
            case CATEGORY -> categoryId != null && sellerId == null;
            case SELLER   -> sellerId != null && categoryId == null;
        };
        if (!ok) throw new BusinessRuleException("Rule scope " + scope + " does not match the target ids supplied");
    }

    // ---- behaviour ----

    /** True when this rule may be applied to something that happens at {@code instant}. */
    public boolean isEffectiveAt(Instant instant) {
        return status == RuleStatus.ACTIVE
            && !instant.isBefore(effectiveFrom)
            && (effectiveTo == null || instant.isBefore(effectiveTo));
    }

    /** True while the rule has no end date. At most one such ACTIVE rule may exist per target (partial unique index). */
    public boolean isOpenEnded() { return status == RuleStatus.ACTIVE && effectiveTo == null; }

    /**
     * Ends this rule at {@code instant} so a replacement can start there.
     * A rule that has not started yet cannot be "ended before it began", so it is deactivated instead.
     */
    public void closeAt(Instant instant) {
        if (!instant.isAfter(effectiveFrom)) {
            deactivate();
        } else {
            this.effectiveTo = instant;
        }
    }

    /** Changes a rule that has not started yet. Scope, target and start date stay fixed. */
    public void revise(int rateBps, CalculationBase base, Long minFeePaise, Long maxFeePaise,
                       Instant effectiveTo, String notes) {
        // Reuse create() so an update passes exactly the same checks as a new rule.
        CommissionRule checked = create(scope, categoryId, sellerId, rateBps, base, minFeePaise, maxFeePaise,
            effectiveFrom, effectiveTo, createdBy, notes);
        this.rateBps = checked.rateBps;
        this.calculationBase = checked.calculationBase;
        this.minFeePaise = checked.minFeePaise;
        this.maxFeePaise = checked.maxFeePaise;
        this.effectiveTo = checked.effectiveTo;
        this.notes = checked.notes;
    }

    public void deactivate() { this.status = RuleStatus.INACTIVE; }

    /** The seller or category this rule targets; null for GLOBAL. */
    public UUID targetId() { return scope == RuleScope.SELLER ? sellerId : categoryId; }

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
