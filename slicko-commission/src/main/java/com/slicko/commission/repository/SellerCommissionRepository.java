package com.slicko.commission.repository;

import com.slicko.commission.domain.SellerCommission;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SellerCommissionRepository
    extends JpaRepository<SellerCommission, Long>, JpaSpecificationExecutor<SellerCommission> {

    /** Idempotency check and the internal repair lookup (endpoints 9 and 18). */
    Optional<SellerCommission> findBySellerOrderId(UUID sellerOrderId);

    boolean existsBySellerOrderId(UUID sellerOrderId);

    List<SellerCommission> findByOrderId(UUID orderId);

    /**
     * Same lookup, but takes a row lock (SELECT ... FOR UPDATE). Refund and cancellation handling uses this so two
     * refunds for one seller order are processed one after the other and cannot both reverse the same money.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from SellerCommission c where c.sellerOrderId = :sellerOrderId")
    Optional<SellerCommission> lockBySellerOrderId(@Param("sellerOrderId") UUID sellerOrderId);
}
