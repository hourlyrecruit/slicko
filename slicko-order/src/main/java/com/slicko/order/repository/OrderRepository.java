package com.slicko.order.repository;

import com.slicko.order.entity.Order;
import com.slicko.order.enums.OrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<Order, Long> {

    Optional<Order> findByPublicId(UUID publicId);

    Optional<Order> findByOrderNumber(String orderNumber);

    Optional<Order> findByPaymentId(UUID paymentId);

    Page<Order> findByCustomerAuthUserId(
        UUID customerAuthUserId,
        Pageable pageable
    );

    Page<Order> findByCustomerAuthUserIdAndStatus(
        UUID customerAuthUserId,
        OrderStatus status,
        Pageable pageable
    );

    Page<Order> findByStatus(
        OrderStatus status,
        Pageable pageable
    );

    Page<Order> findByPlacedAtBetween(
        Instant placedFrom,
        Instant placedTo,
        Pageable pageable
    );

    List<Order> findByStatusIn(Collection<OrderStatus> statuses);

    boolean existsByPublicId(UUID publicId);
}
