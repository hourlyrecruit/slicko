package com.slicko.shipping.repository;

import com.slicko.shipping.entity.DeliveryStatusHistory;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeliveryHistoryRepository extends JpaRepository<DeliveryStatusHistory, Long> {
    List<DeliveryStatusHistory> findByShipmentIdOrderByOccurredAtAsc(Long shipmentId);
}
