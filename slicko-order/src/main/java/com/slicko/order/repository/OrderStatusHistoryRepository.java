package com.slicko.order.repository;

import com.slicko.order.entity.OrderStatusHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OrderStatusHistoryRepository
    extends JpaRepository<OrderStatusHistory, Long> {

    List<OrderStatusHistory> findByOrder_IdOrderByOccurredAtAsc(Long orderId);

    List<OrderStatusHistory> findByOrder_IdOrderByOccurredAtDesc(Long orderId);
}
