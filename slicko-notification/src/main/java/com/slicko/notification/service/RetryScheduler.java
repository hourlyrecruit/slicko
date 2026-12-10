package com.slicko.notification.service;

import com.slicko.notification.entity.DeliveryAttempt;
import com.slicko.notification.entity.Notification;
import com.slicko.notification.enums.NotificationStatus;
import com.slicko.notification.repository.DeliveryAttemptRepository;
import com.slicko.notification.repository.NotificationRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Retries transient failures with backoff (F-NOT-04): attempt 1 immediately, attempts 2-5 after 1, 5, 30 and 120 minutes
 * (Proposed, configurable). A PENDING notification with no attempt yet (consumer crashed before sending) is also picked up.
 */
@Component
public class RetryScheduler {
    private static final Logger log = LoggerFactory.getLogger(RetryScheduler.class);

    private final NotificationRepository notifications;
    private final DeliveryAttemptRepository attempts;
    private final DeliveryService delivery;
    private final List<Long> backoffMinutes;
    private final int batchSize;
    private final long firstAttemptGraceSeconds;

    public RetryScheduler(NotificationRepository notifications, DeliveryAttemptRepository attempts, DeliveryService delivery,
                          @Value("${slicko.notification.retry.backoff-minutes:1,5,30,120}") List<Long> backoffMinutes,
                          @Value("${slicko.notification.retry.batch-size:200}") int batchSize,
                          @Value("${slicko.notification.retry.first-attempt-grace-seconds:60}") long firstAttemptGraceSeconds) {
        this.notifications = notifications; this.attempts = attempts; this.delivery = delivery;
        this.backoffMinutes = backoffMinutes; this.batchSize = batchSize; this.firstAttemptGraceSeconds = firstAttemptGraceSeconds;
    }

    @Scheduled(fixedDelayString = "${slicko.notification.retry.interval-ms:30000}")
    public void retryDue() {
        Instant now = Instant.now();
        for (Notification n : notifications.findByStatusOrderByCreatedAtAsc(NotificationStatus.PENDING, PageRequest.of(0, batchSize))) {
            if (isDue(n, attempts.findFirstByNotificationIdOrderByAttemptNumberDesc(n.getId()), now)) {
                log.debug("Retrying notification {}", n.getPublicId());
                delivery.deliver(n.getId());
            }
        }
    }

    /** Package-visible for tests. */
    boolean isDue(Notification n, Optional<DeliveryAttempt> last, Instant now) {
        if (last.isEmpty()) return n.getCreatedAt().plusSeconds(firstAttemptGraceSeconds).isBefore(now);
        int done = last.get().getAttemptNumber();
        long minutes = backoffMinutes.get(Math.min(done, backoffMinutes.size()) - 1);
        return last.get().getAttemptedAt().plus(Duration.ofMinutes(minutes)).isBefore(now);
    }
}
