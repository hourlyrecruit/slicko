package com.slicko.commission.repository;

import com.slicko.commission.domain.CommissionRule;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CommissionRuleRepository
    extends JpaRepository<CommissionRule, Long>, JpaSpecificationExecutor<CommissionRule> {

    /** Use for an open-ended rule when calling the overlap finders below (they need a concrete upper bound). */
    Instant FAR_FUTURE = Instant.parse("9999-12-31T23:59:59Z");

    Optional<CommissionRule> findByPublicId(UUID publicId);

    // ---- rule resolution (F-COM-02) ----
    // The service takes both result lists, then picks the winner: highest RuleScope.precedence(),
    // then latest effectiveFrom. Two queries keep category rules optional while that decision is open.

    /** Active GLOBAL rules plus the active rules for this seller, effective at {@code at}. */
    @Query("""
            select r from CommissionRule r
            where r.status = com.slicko.commission.domain.enums.RuleStatus.ACTIVE
              and r.effectiveFrom <= :at
              and (r.effectiveTo is null or r.effectiveTo > :at)
              and (r.scope = com.slicko.commission.domain.enums.RuleScope.GLOBAL
                   or (r.scope = com.slicko.commission.domain.enums.RuleScope.SELLER and r.sellerId = :sellerId))
            order by r.effectiveFrom desc, r.id desc
            """)
    List<CommissionRule> findEffectiveGlobalAndSeller(@Param("sellerId") UUID sellerId, @Param("at") Instant at);

    /** Active CATEGORY rules for any of these categories, effective at {@code at}. Pass a non-empty collection. */
    @Query("""
            select r from CommissionRule r
            where r.status = com.slicko.commission.domain.enums.RuleStatus.ACTIVE
              and r.scope = com.slicko.commission.domain.enums.RuleScope.CATEGORY
              and r.categoryId in :categoryIds
              and r.effectiveFrom <= :at
              and (r.effectiveTo is null or r.effectiveTo > :at)
            order by r.effectiveFrom desc, r.id desc
            """)
    List<CommissionRule> findEffectiveForCategories(@Param("categoryIds") Collection<UUID> categoryIds,
                                                    @Param("at") Instant at);

    // ---- overlap checks when creating a rule (F-COM-01) ----
    // Two windows [from, to) overlap when existing.from < to and (existing.to is null or existing.to > from).

    @Query("""
            select r from CommissionRule r
            where r.status = com.slicko.commission.domain.enums.RuleStatus.ACTIVE
              and r.scope = com.slicko.commission.domain.enums.RuleScope.GLOBAL
              and r.effectiveFrom < :to
              and (r.effectiveTo is null or r.effectiveTo > :from)
            """)
    List<CommissionRule> findActiveOverlappingGlobal(@Param("from") Instant from, @Param("to") Instant to);

    @Query("""
            select r from CommissionRule r
            where r.status = com.slicko.commission.domain.enums.RuleStatus.ACTIVE
              and r.scope = com.slicko.commission.domain.enums.RuleScope.SELLER
              and r.sellerId = :sellerId
              and r.effectiveFrom < :to
              and (r.effectiveTo is null or r.effectiveTo > :from)
            """)
    List<CommissionRule> findActiveOverlappingForSeller(@Param("sellerId") UUID sellerId,
                                                        @Param("from") Instant from, @Param("to") Instant to);

    @Query("""
            select r from CommissionRule r
            where r.status = com.slicko.commission.domain.enums.RuleStatus.ACTIVE
              and r.scope = com.slicko.commission.domain.enums.RuleScope.CATEGORY
              and r.categoryId = :categoryId
              and r.effectiveFrom < :to
              and (r.effectiveTo is null or r.effectiveTo > :from)
            """)
    List<CommissionRule> findActiveOverlappingForCategory(@Param("categoryId") UUID categoryId,
                                                          @Param("from") Instant from, @Param("to") Instant to);
}
