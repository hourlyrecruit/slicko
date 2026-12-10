package com.slicko.order.repository;

import com.slicko.order.entity.ProcessedEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface ProcessedEventRepository extends JpaRepository<ProcessedEvent, Long> {
    Optional<ProcessedEvent> findByConsumerGroupAndEventId(String consumerGroup, UUID eventId);
}
