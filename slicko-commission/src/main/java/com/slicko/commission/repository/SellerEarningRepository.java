package com.slicko.commission.repository;

import com.slicko.commission.domain.SellerEarning;
import com.slicko.commission.domain.enums.EarningEntryType;
import com.slicko.commission.domain.enums.EarningStatus;
import com.slicko.commission.repository.projection.LedgerTotals;
import com.slicko.commission.repository.projection.StatusTotal;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SellerEarningRepository
    extends JpaRepository<SellerEarning, Long>, JpaSpecificationExecutor<SellerEarning> {

    Optional<SellerEarning> findByPublicId(UUID publicId);

    List<SellerEarning> findBySellerOrderIdOrderByIdAsc(UUID sellerOrderId);

    /** F-COM-03: the lines to flip to ELIGIBLE when an order is delivered. */
    List<SellerEarning> findBySellerOrderIdAndStatus(UUID sellerOrderId, EarningStatus status);

    /** Mirrors the unique index uq_seller_earnings_entry; lets the service skip a repost without an exception. */
    boolean existsBySellerOrderIdAndEntryTypeAndReferenceId(UUID sellerOrderId, EarningEntryType entryType,
                                                            UUID referenceId);

    // ---- seller summary (F-COM-05) ----

    /** pendingPaise, eligiblePaise and settledPaise are the entries of this list. REVERSED lines are excluded. */
    @Query("""
            select new com.slicko.commission.repository.projection.StatusTotal(e.status, coalesce(sum(e.netAmountPaise), 0L))
            from SellerEarning e
            where e.sellerId = :sellerId
              and e.status <> com.slicko.commission.domain.enums.EarningStatus.REVERSED
            group by e.status
            """)
    List<StatusTotal> sumNetByStatus(@Param("sellerId") UUID sellerId);

    /** lifetimeGrossPaise, lifetimeCommissionPaise and adjustedPaise. Always returns one row. */
    @Query("""
            select new com.slicko.commission.repository.projection.LedgerTotals(
                coalesce(sum(e.grossAmountPaise), 0L),
                coalesce(sum(e.commissionAmountPaise), 0L),
                coalesce(sum(e.adjustmentAmountPaise), 0L))
            from SellerEarning e
            where e.sellerId = :sellerId
              and e.status <> com.slicko.commission.domain.enums.EarningStatus.REVERSED
            """)
    LedgerTotals totalsFor(@Param("sellerId") UUID sellerId);

    // ---- refunds (F-COM-04) ----

    /**
     * Payable already taken back from this seller order by reversal lines, as a positive number.
     * Together with CommissionAdjustmentRepository.sumCommissionReversed it gives the gross reversed so far,
     * which is what stops a reversal from exceeding the original amount.
     */
    @Query("""
            select coalesce(-sum(e.netAmountPaise), 0L)
            from SellerEarning e
            where e.sellerOrderId = :sellerOrderId
              and e.entryType in (com.slicko.commission.domain.enums.EarningEntryType.REFUND_REVERSAL,
                                  com.slicko.commission.domain.enums.EarningEntryType.CANCELLATION_REVERSAL)
              and e.status <> com.slicko.commission.domain.enums.EarningStatus.REVERSED
            """)
    long sumReversedPayable(@Param("sellerOrderId") UUID sellerOrderId);

    // ---- settlement batches (F-COM-06) ----

    /**
     * The lines a new batch may take: ELIGIBLE, not yet allocated, eligible within [from, to).
     * Locked FOR UPDATE and ordered by id (a fixed order avoids deadlocks) so two admins creating batches for the
     * same seller cannot read the same lines. uq_settlement_items_earning remains the final safety net.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select e from SellerEarning e
            where e.sellerId = :sellerId
              and e.status = com.slicko.commission.domain.enums.EarningStatus.ELIGIBLE
              and e.settlementId is null
              and e.eligibleAt >= :from and e.eligibleAt < :to
            order by e.id
            """)
    List<SellerEarning> lockSettleable(@Param("sellerId") UUID sellerId,
                                       @Param("from") Instant from, @Param("to") Instant to);
}
