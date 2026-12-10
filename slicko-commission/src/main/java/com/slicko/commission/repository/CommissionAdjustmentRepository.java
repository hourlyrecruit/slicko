package com.slicko.commission.repository;

import com.slicko.commission.domain.CommissionAdjustment;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CommissionAdjustmentRepository
    extends JpaRepository<CommissionAdjustment, Long>, JpaSpecificationExecutor<CommissionAdjustment> {

    Optional<CommissionAdjustment> findByPublicId(UUID publicId);

    List<CommissionAdjustment> findBySellerOrderIdOrderByIdAsc(UUID sellerOrderId);

    /** Idempotency: has this refund already been turned into an adjustment for this seller order? */
    boolean existsBySellerOrderIdAndRefundId(UUID sellerOrderId, UUID refundId);

    /** Commission given back so far through refunds and cancellations, as a positive number. */
    @Query("""
            select coalesce(-sum(a.amountPaise), 0L)
            from CommissionAdjustment a
            where a.sellerOrderId = :sellerOrderId
              and a.status = com.slicko.commission.domain.enums.AdjustmentStatus.APPLIED
              and a.adjustmentType in (com.slicko.commission.domain.enums.AdjustmentType.REFUND,
                                       com.slicko.commission.domain.enums.AdjustmentType.CANCELLATION)
            """)
    long sumCommissionReversed(@Param("sellerOrderId") UUID sellerOrderId);
}
