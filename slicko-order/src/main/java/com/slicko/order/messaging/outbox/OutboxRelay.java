package com.slicko.order.messaging.outbox;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.slicko.order.entity.OutboxEvent;
import com.slicko.order.enums.OutboxStatus;
import com.slicko.order.messaging.event.EventEnvelope;
import com.slicko.order.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Component
@RequiredArgsConstructor
@Slf4j
public class OutboxRelay {
    private final OutboxEventRepository outboxRepository;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final ObjectMapper objectMapper;

    @Scheduled(fixedDelayString = "${slicko.order.outbox.poll-interval-ms:1000}")
    @Transactional
    public void relayPendingEvents() {
        for (OutboxEvent event : outboxRepository
            .findTop100ByStatusAndNextAttemptAtLessThanEqualOrderByCreatedAtAsc(
                OutboxStatus.PENDING, Instant.now())) {
            try {
                JsonNode payload = objectMapper.readTree(event.getPayload());
                JsonNode headers = objectMapper.readTree(event.getHeaders());
                String correlationId = headers.path("correlationId").asText(null);
                UUID aggregateId = UUID.fromString(event.getAggregateId());
                UUID eventId = UUID.nameUUIDFromBytes(
                    ("slicko-order-outbox:" + event.getId()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                EventEnvelope<JsonNode> envelope = new EventEnvelope<>(
                    eventId,
                    event.getEventType(),
                    aggregateId,
                    event.getCreatedAt(),
                    1,
                    correlationId,
                    payload
                );
                kafkaTemplate.send(event.getTopic(), event.getAggregateId(), envelope).get();
                event.setStatus(OutboxStatus.PUBLISHED);
                event.setPublishedAt(Instant.now());
                event.setLastError(null);
                outboxRepository.save(event);
            } catch (Exception exception) {
                event.setStatus(OutboxStatus.PENDING);
                event.setAttempts(event.getAttempts() + 1);
                event.setLastError(exception.getMessage());
                event.setNextAttemptAt(Instant.now().plusSeconds(
                    Math.min(300, 2L * Math.max(1, event.getAttempts()))));
                outboxRepository.save(event);
                log.warn("Could not publish outbox event id={} type={}",
                    event.getId(), event.getEventType(), exception);
            }
        }
    }
}
