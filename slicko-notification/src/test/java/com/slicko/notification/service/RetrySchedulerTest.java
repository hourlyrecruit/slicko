package com.slicko.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.slicko.notification.entity.DeliveryAttempt;
import com.slicko.notification.entity.Notification;
import com.slicko.notification.repository.DeliveryAttemptRepository;
import com.slicko.notification.repository.NotificationRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class RetrySchedulerTest {
    private final RetryScheduler scheduler = new RetryScheduler(mock(NotificationRepository.class),
            mock(DeliveryAttemptRepository.class), mock(DeliveryService.class), List.of(1L, 5L, 30L, 120L), 200, 60);
    private final Instant now = Instant.parse("2026-12-10T12:00:00Z");

    private DeliveryAttempt attempt(int number, Instant at) {
        DeliveryAttempt a = new DeliveryAttempt();
        a.setAttemptNumber(number);
        a.setAttemptedAt(at);
        return a;
    }

    private Notification created(Instant at) {
        Notification n = new Notification();
        ReflectionTestUtils.setField(n, "createdAt", at);
        return n;
    }

    @Test void backoffIsOneFiveThirtyAndOneTwentyMinutes() {
        Notification n = created(now.minusSeconds(86400));
        assertThat(scheduler.isDue(n, Optional.of(attempt(1, now.minusSeconds(30))), now)).isFalse();     // 1 min not elapsed
        assertThat(scheduler.isDue(n, Optional.of(attempt(1, now.minusSeconds(61))), now)).isTrue();
        assertThat(scheduler.isDue(n, Optional.of(attempt(2, now.minusSeconds(4 * 60))), now)).isFalse(); // 5 min
        assertThat(scheduler.isDue(n, Optional.of(attempt(2, now.minusSeconds(5 * 60 + 1))), now)).isTrue();
        assertThat(scheduler.isDue(n, Optional.of(attempt(3, now.minusSeconds(29 * 60))), now)).isFalse(); // 30 min
        assertThat(scheduler.isDue(n, Optional.of(attempt(3, now.minusSeconds(30 * 60 + 1))), now)).isTrue();
        assertThat(scheduler.isDue(n, Optional.of(attempt(4, now.minusSeconds(119 * 60))), now)).isFalse(); // 120 min
        assertThat(scheduler.isDue(n, Optional.of(attempt(4, now.minusSeconds(120 * 60 + 1))), now)).isTrue();
    }

    @Test void pendingWithoutAttemptWaitsOnlyForTheInlineFirstAttempt() {
        assertThat(scheduler.isDue(created(now.minusSeconds(10)), Optional.empty(), now)).isFalse();
        assertThat(scheduler.isDue(created(now.minusSeconds(120)), Optional.empty(), now)).isTrue();
    }
}
