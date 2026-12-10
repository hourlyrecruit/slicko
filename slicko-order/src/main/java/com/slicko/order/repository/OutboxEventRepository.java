package com.slicko.order.repository;

import com.slicko.order.entity.OutboxEvent;
import com.slicko.order.enums.OutboxStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.List;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {
    List<OutboxEvent> findTop100ByStatusAndNextAttemptAtLessThanEqualOrderByCreatedAtAsc(
        OutboxStatus status, Instant nextAttemptAt);
}
