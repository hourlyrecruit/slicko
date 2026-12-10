package com.slicko.commission.messaging.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.TimeUnit;

/** Publishes committed outbox rows. At-least-once: consumers deduplicate on eventId. */
@Component
@ConditionalOnProperty(name = "slicko.outbox.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxRepository outbox;
    private final KafkaTemplate<Object, Object> kafka;

    public OutboxRelay(OutboxRepository outbox, KafkaTemplate<Object, Object> kafka) {
        this.outbox = outbox;
        this.kafka = kafka;
    }

    @Scheduled(fixedDelayString = "${slicko.outbox.delay-ms:5000}")
    public void relay() {
        for (OutboxEvent row : outbox.findTop100ByPublishedAtIsNullOrderByCreatedAtAsc()) {
            try {
                // The payload column already holds the full event envelope.
                kafka.send(row.getTopic(), row.getEventKey(), row.getPayload()).get(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                log.warn("Outbox publish failed for {}; will retry", row.getId(), e);
                return;                                   // keep the order; try again next run
            }
            row.markPublished(Instant.now());
            outbox.save(row);
        }
    }
}
