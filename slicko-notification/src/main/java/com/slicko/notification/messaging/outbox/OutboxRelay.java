package com.slicko.notification.messaging.outbox;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Publishes PENDING outbox rows after commit, in id order, with bounded exponential backoff
 * (database-overview.md s11.1). A row is never deleted.
 */
@Component
public class OutboxRelay {
    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxRepository outbox;
    private final KafkaTemplate<String, String> kafka;
    private final int batchSize;
    private final int maxAttempts;
    private final long maxBackoffSeconds;

    public OutboxRelay(OutboxRepository outbox, KafkaTemplate<String, String> kafka,
                       @Value("${slicko.outbox.batch-size:50}") int batchSize,
                       @Value("${slicko.outbox.max-attempts:20}") int maxAttempts,
                       @Value("${slicko.outbox.max-backoff-seconds:300}") long maxBackoffSeconds) {
        this.outbox = outbox; this.kafka = kafka;
        this.batchSize = batchSize; this.maxAttempts = maxAttempts; this.maxBackoffSeconds = maxBackoffSeconds;
    }

    @Scheduled(fixedDelayString = "${slicko.outbox.relay-interval-ms:1000}")
    public void relay() {
        for (OutboxEvent e : outbox.findByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(
                OutboxEvent.PENDING, Instant.now(), PageRequest.of(0, batchSize))) {
            try {
                ProducerRecord<String, String> rec = new ProducerRecord<>(e.getTopic(), e.getAggregateId(), e.getPayload());
                if (e.getHeaders() != null) {
                    rec.headers().add("outbox-event-id", String.valueOf(e.getId()).getBytes(StandardCharsets.UTF_8));
                }
                kafka.send(rec).get(10, TimeUnit.SECONDS);
                e.setStatus(OutboxEvent.PUBLISHED);
                e.setPublishedAt(Instant.now());
                e.setLastError(null);
                outbox.save(e);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception ex) {
                int attempts = e.getAttempts() + 1;
                e.setAttempts(attempts);
                e.setLastError(String.valueOf(ex.getMessage()));
                long delay = Math.min(maxBackoffSeconds, 1L << Math.min(attempts, 20));
                e.setNextAttemptAt(Instant.now().plusSeconds(delay));
                if (attempts >= maxAttempts) e.setStatus(OutboxEvent.FAILED);
                outbox.save(e);
                log.warn("Outbox publish failed id={} type={} attempt={}", e.getId(), e.getEventType(), attempts);
                break;   // keep id order: do not publish later rows ahead of a failed one
            }
        }
    }
}
