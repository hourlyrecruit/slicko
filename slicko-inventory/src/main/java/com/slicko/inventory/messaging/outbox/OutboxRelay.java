
package com.slicko.inventory.messaging.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
public class OutboxRelay {

    private static final Logger log =
        LoggerFactory.getLogger(OutboxRelay.class);

    private static final int BATCH_SIZE = 100;
    private static final int MAX_ATTEMPTS = 10;

    private final OutboxRepository outboxRepository;
    private final KafkaTemplate<String, Object> kafkaTemplate;

    @Value("${slicko.inventory.outbox.retry-delay-seconds:30}")
    private long retryDelaySeconds;

    public OutboxRelay(
        OutboxRepository outboxRepository,
        KafkaTemplate<String, Object> kafkaTemplate) {
        this.outboxRepository = outboxRepository;
        this.kafkaTemplate = kafkaTemplate;
    }

    @Scheduled(
        fixedDelayString =
            "${slicko.inventory.outbox.poll-interval-ms:5000}"
    )
    public void publishPendingEvents() {

        List<OutboxEvent> events = loadPendingEvents();

        for (OutboxEvent event : events) {
            publish(event);
        }
    }

    @Transactional(readOnly = true)
    public List<OutboxEvent> loadPendingEvents() {

        return outboxRepository
            .findByStatusAndNextAttemptAtLessThanEqualOrderByCreatedAtAsc(
                "PENDING",
                LocalDateTime.now(),
                PageRequest.of(0, BATCH_SIZE)
            );
    }

    private void publish(OutboxEvent event) {

        try {
            kafkaTemplate.send(
                event.getTopic(),
                event.getEventKey(),
                event.getPayload()
            ).get(10, TimeUnit.SECONDS);

            markPublished(event.getId());

        } catch (Exception exception) {

            log.error(
                "Failed to publish outbox event: {}",
                event.getEventId(),
                exception
            );

            markFailed(event.getId(), exception.getMessage());
        }
    }

    @Transactional
    public void markPublished(Long eventId) {

        outboxRepository.findById(eventId).ifPresent(event -> {
            event.setStatus("PUBLISHED");
            event.setPublishedAt(LocalDateTime.now());
            event.setLastError(null);
            outboxRepository.save(event);
        });
    }

    @Transactional
    public void markFailed(Long eventId, String errorMessage) {

        outboxRepository.findById(eventId).ifPresent(event -> {

            int attempts = event.getAttempts() + 1;
            event.setAttempts(attempts);
            event.setLastError(errorMessage);

            if (attempts >= MAX_ATTEMPTS) {
                event.setStatus("DEAD");
            } else {
                event.setStatus("PENDING");
                event.setNextAttemptAt(
                    LocalDateTime.now()
                        .plusSeconds(retryDelaySeconds)
                );
            }

            outboxRepository.save(event);
        });
    }
}
