package com.slicko.auth.repository;

import com.slicko.auth.entity.ProcessedEvent;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessedEventRepository extends JpaRepository<ProcessedEvent, Long> {
    boolean existsByConsumerGroupAndEventId(String consumerGroup, UUID eventId);
}