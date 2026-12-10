package com.slicko.auth.messaging;

import com.slicko.auth.entity.OutboxEvent;
import com.slicko.auth.repository.OutboxEventRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.internals.RecordHeader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

@Component
public class OutboxRelay {
    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final String PRODUCER = "slicko-auth";

    private final OutboxEventRepository outboxRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper mapper = new ObjectMapper();

    @Value("${outbox.relay.enabled:true}")
    private boolean enabled;

    public OutboxRelay(OutboxEventRepository outboxRepository,
                       @Qualifier("stringKafkaTemplate") KafkaTemplate<String, String> kafkaTemplate) {
        this.outboxRepository = outboxRepository;
        this.kafkaTemplate = kafkaTemplate;
    }

    @Scheduled(fixedDelayString = "${outbox.relay.delay-ms:5000}")
    public void relay() {
        if (!enabled) return;
        List<OutboxEvent> rows;
        try {
            rows = outboxRepository.findTop100ByPublishedAtIsNullOrderByCreatedAtAsc();
        } catch (Exception e) {
            log.error("Outbox relay failed to load rows", e);
            return;
        }
        for (OutboxEvent row : rows) {
            try {
                publishOne(row.getId());
            } catch (Exception e) {
                log.error("Failed to publish outbox event {}", row.getId(), e);
            }
        }
    }

    @Transactional
    public void publishOne(UUID id) {
        OutboxEvent row = outboxRepository.findById(id).orElse(null);
        if (row == null || row.getPublishedAt() != null) return;

        String value = buildEnvelope(row);
        ProducerRecord<String, String> record = new ProducerRecord<>(row.getTopic(), row.getEventKey(), value);
        record.headers().add(new RecordHeader("eventId", row.getId().toString().getBytes()));
        record.headers().add(new RecordHeader("eventType", row.getEventType().getBytes()));
        if (row.getHeaders() != null) {
            // no-op: headers already embedded if needed
        }
        try {
            kafkaTemplate.send(record).get(10, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new RuntimeException("Kafka publish failed", e);
        }
        row.setPublishedAt(OffsetDateTime.now());
        outboxRepository.save(row);
    }

    private String buildEnvelope(OutboxEvent row) {
        ObjectNode env = mapper.createObjectNode();
        env.put("eventId", row.getId().toString());
        env.put("eventType", row.getEventType());
        env.put("aggregateId", row.getAggregateId());
        env.put("occurredAt", row.getCreatedAt().toString());
        env.put("version", 1);
        env.put("producer", PRODUCER);
        // payload
        JsonNode payloadNode;
        try {
            payloadNode = mapper.readTree(row.getPayload());
        } catch (Exception e) {
            payloadNode = mapper.createObjectNode();
        }
        env.set("payload", payloadNode);
        // correlationId from headers if present
        String correlationId = null;
        if (row.getHeaders() != null) {
            try {
                JsonNode h = mapper.readTree(row.getHeaders());
                if (h.has("correlationId")) correlationId = h.get("correlationId").asText();
            } catch (Exception ignored) {}
        }
        if (correlationId != null) env.put("correlationId", correlationId);
        else env.putNull("correlationId");
        return env.toString();
    }
}
