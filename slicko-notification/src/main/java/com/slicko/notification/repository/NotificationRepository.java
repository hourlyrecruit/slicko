package com.slicko.notification.repository;

import com.slicko.notification.entity.Notification;
import com.slicko.notification.enums.NotificationStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface NotificationRepository extends JpaRepository<Notification, Long>, JpaSpecificationExecutor<Notification> {
    Optional<Notification> findByPublicId(UUID publicId);
    boolean existsByDedupeKey(String dedupeKey);
    Optional<Notification> findByDedupeKey(String dedupeKey);
    List<Notification> findByStatusOrderByCreatedAtAsc(NotificationStatus status, Pageable pageable);
}
