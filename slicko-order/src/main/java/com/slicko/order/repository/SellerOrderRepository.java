package com.slicko.order.repository;

import com.slicko.order.entity.SellerOrder;
import com.slicko.order.enums.SellerOrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SellerOrderRepository
    extends JpaRepository<SellerOrder, Long> {

    Optional<SellerOrder> findByPublicId(UUID publicId);

    Optional<SellerOrder> findBySellerOrderNumber(String sellerOrderNumber);

    Optional<SellerOrder> findByPublicIdAndSellerId(
        UUID publicId,
        UUID sellerId
    );

    Page<SellerOrder> findBySellerId(
        UUID sellerId,
        Pageable pageable
    );

    Page<SellerOrder> findBySellerIdAndStatus(
        UUID sellerId,
        SellerOrderStatus status,
        Pageable pageable
    );

    List<SellerOrder> findByOrderId(Long orderId);

    List<SellerOrder> findByOrderIdAndStatusIn(
        Long orderId,
        Collection<SellerOrderStatus> statuses
    );
    List<SellerOrder> findByOrder_Id(Long orderId);

    List<SellerOrder> findByOrder_IdAndStatusIn(
        Long orderId,
        Collection<SellerOrderStatus> statuses
    );

    long countByOrderId(Long orderId);

    boolean existsByPublicId(UUID publicId);
}
