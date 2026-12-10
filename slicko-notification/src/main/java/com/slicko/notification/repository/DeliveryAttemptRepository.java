package com.slicko.notification.repository;

import com.slicko.notification.entity.DeliveryAttempt;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeliveryAttemptRepository extends JpaRepository<DeliveryAttempt, Long> {
    Optional<DeliveryAttempt> findFirstByNotificationIdOrderByAttemptNumberDesc(Long notificationId);
    List<DeliveryAttempt> findByNotificationIdOrderByAttemptNumberAsc(Long notificationId);
    long countByNotificationId(Long notificationId);
}
