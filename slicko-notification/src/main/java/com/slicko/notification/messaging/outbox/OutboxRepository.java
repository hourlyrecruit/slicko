package com.slicko.notification.messaging.outbox;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OutboxRepository extends JpaRepository<OutboxEvent, Long> {
    /** PENDING rows due for publishing, in id (relay) order. */
    List<OutboxEvent> findByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(String status, Instant now, Pageable pageable);
}
