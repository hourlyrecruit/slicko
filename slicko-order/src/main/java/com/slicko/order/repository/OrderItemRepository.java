package com.slicko.order.repository;

import com.slicko.order.entity.OrderItem;
import com.slicko.order.enums.ItemStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {

    Optional<OrderItem> findByPublicId(UUID publicId);

    List<OrderItem> findByOrder_Id(Long orderId);

    List<OrderItem> findBySellerOrder_Id(Long sellerOrderId);

    List<OrderItem> findBySku(String sku);

    List<OrderItem> findByOrder_IdAndStatus(
        Long orderId,
        ItemStatus status
    );

    List<OrderItem> findBySellerOrder_IdAndStatusIn(
        Long sellerOrderId,
        Collection<ItemStatus> statuses
    );

    boolean existsByPublicId(UUID publicId);
}
