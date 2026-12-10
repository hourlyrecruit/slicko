package com.slicko.payment.messaging.outbox;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.common.event.EventEnvelope;
import com.slicko.payment.config.PaymentProperties;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class OutboxRelay {
    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String, Object> kafka;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactions;

    public OutboxRelay(
        JdbcTemplate jdbc, KafkaTemplate<String, Object> kafka, ObjectMapper objectMapper,
        PlatformTransactionManager transactionManager
    ) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.objectMapper = objectMapper;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Scheduled(fixedDelayString = "${slicko.payment.outbox.poll-interval-ms:1000}")
    public void relay() {
        transactions.executeWithoutResult(status -> {
            List<OutboxRow> rows = jdbc.query("""
                SELECT id, aggregate_id, topic, event_type, payload, created_at
                FROM outbox_events WHERE published_at IS NULL
                ORDER BY created_at LIMIT 100 FOR UPDATE SKIP LOCKED
                """, (rs, row) -> new OutboxRow(rs.getObject("id", UUID.class),
                rs.getString("aggregate_id"), rs.getString("topic"), rs.getString("event_type"),
                rs.getString("payload"), rs.getTimestamp("created_at").toInstant()));
            for (OutboxRow row : rows) {
                try {
                    JsonNode payload = objectMapper.readTree(row.payload());
                    UUID eventId = UUID.nameUUIDFromBytes(
                        ("slicko-payment-outbox:" + row.id()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    EventEnvelope<JsonNode> event = new EventEnvelope<>(
                        eventId, row.eventType(), 1, row.createdAt(), null, null,
                        "payment-service", row.aggregateId(), payload);
                    kafka.send(row.topic(), row.aggregateId(), event).get(10, TimeUnit.SECONDS);
                    jdbc.update("UPDATE outbox_events SET published_at = now() WHERE id = ?", row.id());
                } catch (Exception exception) {
                    log.error("Outbox publication failed for eventId={} type={}",
                        row.id(), row.eventType(), exception);
                }
            }
        });
    }

    private record OutboxRow(
        UUID id, String aggregateId, String topic, String eventType, String payload, Instant createdAt
    ) {}
}
