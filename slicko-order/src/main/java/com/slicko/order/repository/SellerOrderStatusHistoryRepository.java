package com.slicko.order.repository;

import com.slicko.order.entity.SellerOrderStatusHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SellerOrderStatusHistoryRepository
    extends JpaRepository<SellerOrderStatusHistory, Long> {

    List<SellerOrderStatusHistory>
    findBySellerOrder_IdOrderByOccurredAtAsc(Long sellerOrderId);

    List<SellerOrderStatusHistory>
    findByOrder_IdOrderByOccurredAtAsc(Long orderId);
}
